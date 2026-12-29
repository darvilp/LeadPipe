package org.schabi.newpipe.extractor.bulletComments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.os.Handler;
import android.os.Looper;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.CancellableCall;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.services.bilibili.BilibiliWebSocketClient;
import org.schabi.newpipe.extractor.services.niconico.extractors.NiconicoBulletCommentsExtractor;
import org.schabi.newpipe.extractor.services.niconico.extractors.NiconicoCommentsCache;
import org.schabi.newpipe.extractor.services.niconico.extractors.NiconicoWatchDataCache;
import org.schabi.newpipe.extractor.services.youtube.WatchDataCache;
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeBulletCommentsExtractor;
import org.schabi.newpipe.extractor.stream.StreamType;

import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class LiveChatTest {
    private static final String URL = "https://example.invalid/chat";
    private static final ListLinkHandler LINK = new ListLinkHandler(URL, URL, "fixture",
            Collections.emptyList(), Collections.emptyList());

    @Test
    public void blockedDnsLeavesPlaybackResponsiveAndDisconnectClosesAttempt() throws Exception {
        final BilibiliWebSocketClient client = new BilibiliWebSocketClient(1, "test");
        final BilibiliWebSocketClient.WrappedWebSocketClient socket = client.getWebSocketClient();
        final CountDownLatch resolving = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch responsive = new CountDownLatch(1);
        socket.setDnsResolver(uri -> {
            resolving.countDown();
            try {
                release.await(15, TimeUnit.SECONDS);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new UnknownHostException("Offline fixture");
        });

        try {
            final Handler main = new Handler(Looper.getMainLooper());
            main.post(() -> {
                try {
                    client.wrappedReconnect();
                    client.wrappedReconnect();
                    main.post(responsive::countDown);
                } catch (final URISyntaxException e) {
                    throw new AssertionError(e);
                }
            });
            assertTrue(resolving.await(8, TimeUnit.SECONDS));
            assertTrue(responsive.await(4, TimeUnit.SECONDS));
            assertSame(socket, client.getWebSocketClient());
            client.disconnect();
            for (int i = 0; i < 100 && !socket.getSocket().isClosed(); i++) Thread.sleep(25);
            assertTrue(socket.getSocket().isClosed());
        } finally {
            client.disconnect();
            release.countDown();
        }
    }

    @Test
    public void replayDeduplicatesBoundsHistoryAndDiscardsStaleSeeks() throws Exception {
        final WatchDataCache cache = new WatchDataCache();
        cache.init(URL);
        cache.streamType = StreamType.VIDEO_STREAM;
        final CountDownLatch fetched = new CountDownLatch(1);
        final CountDownLatch replayed = new CountDownLatch(1);
        final AtomicInteger stage = new AtomicInteger();
        final AtomicReference<Runnable> lateResponse = new AtomicReference<>();
        final YoutubeBulletCommentsExtractor extractor =
                new YoutubeBulletCommentsExtractor(ServiceList.YouTube, LINK, cache) {
            @Override
            protected void fetchMessages(final long request) {
                if (stage.compareAndSet(0, 1)) {
                    for (int i = 0; i < 5000; i++) {
                        final int value = i;
                        offer(request, String.valueOf(i), () -> Duration.ofMillis(value));
                    }
                    offer(request, "4999", () -> Duration.ofMillis(6000));
                    // ID 0 has aged out of the overlap window and should be accepted again.
                    offer(request, "0", () -> {
                        // An arrival while rendering a drained batch must survive for the next tick.
                        offer(request, "during", () -> Duration.ofMillis(6001));
                        return Duration.ZERO;
                    });
                    lateResponse.set(() -> offer(request, "old", () -> Duration.ofMillis(6002)));
                    fetched.countDown();
                } else if (stage.compareAndSet(2, 3)) {
                    offer(request, "4999", () -> Duration.ofMillis(10));
                    replayed.countDown();
                }
            }
        };
        try {
            extractor.setCurrentPlayPosition(5000);
            extractor.reconnect();
            assertTrue(fetched.await(12, TimeUnit.SECONDS));
            final List<BulletCommentsInfoItem> items = extractor.getLiveMessages();
            assertEquals(300, items.size());
            assertEquals(4999, items.get(298).getDuration().toMillis());
            assertEquals(0, items.get(299).getDuration().toMillis());
            assertEquals(6001, extractor.getLiveMessages().get(0).getDuration().toMillis());
            assertTrue(extractor.getLiveMessages().isEmpty());
            extractor.setCurrentPlayPosition(10);
            lateResponse.get().run();
            assertTrue(extractor.getLiveMessages().isEmpty());
            stage.set(2);
            assertTrue(replayed.await(8, TimeUnit.SECONDS));
            assertEquals(10, extractor.getLiveMessages().get(0).getDuration().toMillis());
        } finally {
            extractor.disconnect();
        }
    }

    @Test
    public void niconicoPollsShareWorkersAndFetchRepeatedSegmentsOnlyOnce() throws Exception {
        final int channels = 8;
        final Set<Thread> workers = ConcurrentHashMap.newKeySet();
        final AtomicInteger requests = new AtomicInteger();
        final CountDownLatch done = new CountDownLatch(channels);
        final Downloader fixture = new Downloader() {
            @Override
            public Response execute(final Request request) {
                workers.add(Thread.currentThread());
                final byte[] bytes;
                if (request.url().contains("/segment/")) {
                    requests.incrementAndGet();
                    bytes = new byte[] {0x61, 0x3a, 0x40, 0x01, 0x18, 0x05};
                } else {
                    final String segment = "https://example.invalid/segment/1";
                    bytes = (segment + " " + segment).getBytes(StandardCharsets.UTF_8);
                }
                return new Response(200, "OK", null, "", bytes, request.url());
            }

            @Override
            public CancellableCall executeAsync(final Request request, final AsyncCallback callback) {
                throw new AssertionError("Unexpected async request");
            }
        };
        final List<NiconicoBulletCommentsExtractor> active = new ArrayList<>();
        try {
            for (int i = 0; i < channels; i++) {
                final NiconicoWatchDataCache cache = new NiconicoWatchDataCache();
                cache.setThreadServer(URL);
                final NiconicoBulletCommentsExtractor extractor = new NiconicoBulletCommentsExtractor(
                        ServiceList.NicoNico, LINK, cache, new NiconicoCommentsCache()) {
                    @Override
                    public Downloader getDownloader() {
                        return fixture;
                    }

                    @Override
                    protected void fetchMessages(final long request) throws java.io.IOException,
                            org.schabi.newpipe.extractor.exceptions.ReCaptchaException {
                        super.fetchMessages(request);
                        done.countDown();
                    }
                };
                active.add(extractor);
                extractor.onFetchPage(fixture);
                extractor.reconnect();
                extractor.reconnect();
            }
            assertTrue(done.await(10, TimeUnit.SECONDS));
            assertEquals(channels, requests.get());
            assertTrue(workers.size() <= 2);
            for (final NiconicoBulletCommentsExtractor extractor : active) {
                assertEquals(1, extractor.getLiveMessages().size());
                assertTrue(extractor.getLiveMessages().isEmpty());
            }
        } finally {
            active.forEach(NiconicoBulletCommentsExtractor::disconnect);
        }
    }
}
