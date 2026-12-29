package org.schabi.newpipe.extractor.sponsorblock;

import org.junit.Test;
import org.schabi.newpipe.extractor.downloader.CancellableCall;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.util.SponsorBlockHelper;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class SponsorBlockRequestTest {
    private static final class DelayedDownloader extends Downloader {
        final CountDownLatch cancelled = new CountDownLatch(1);
        AsyncCallback callback;

        @Override
        public Response execute(Request request) {
            throw new AssertionError("Blocking request");
        }

        @Override
        public CancellableCall executeAsync(Request request, AsyncCallback result) {
            callback = result;
            return new CancellableCall(null) {
                @Override
                public void cancel() {
                    cancelled.countDown();
                }
            };
        }

        CompletableFuture<SponsorBlockSegment[]> start(long deadline) {
            return SponsorBlockExtractorHelper.requestSegments(
                    this, "https://example.invalid", "wanted", 0, "https://example.invalid/", deadline);
        }

        void respond() throws Exception {
            String body = "[{\"videoID\":\"other\",\"segments\":[{}]},"
                    + "{\"videoID\":\"wanted\",\"segments\":[{\"UUID\":\"a\","
                    + "\"segment\":[0,7.5],\"category\":\"intro\",\"actionType\":\"skip\"}]}]";
            callback.onSuccess(new Response(200, "OK", null, body, null, null));
        }
    }

    @Test
    public void delayedResultFiltersOtherVideosAndSkipsAnIntroFromZero() throws Exception {
        DelayedDownloader downloader = new DelayedDownloader();
        CompletableFuture<SponsorBlockSegment[]> result = downloader.start(10_000);
        assertFalse(result.isDone());
        downloader.respond();
        SponsorBlockSegment[] segments = result.get(1, TimeUnit.SECONDS);
        assertEquals(1, segments.length);
        assertSame(segments[0], SponsorBlockHelper.getSkippableSponsorBlockSegment(segments, 0));
        assertSame(segments[0], SponsorBlockHelper.getSkippableSponsorBlockSegment(segments, 800));
        assertEquals(7500, SponsorBlockHelper.calculateSkipTarget(segments[0], false));
        assertNull(SponsorBlockHelper.getSkippableSponsorBlockSegment(segments, 8000));
    }

    @Test
    public void timeoutCancelsUnderlyingCallAndIgnoresLateResponses() throws Exception {
        DelayedDownloader downloader = new DelayedDownloader();
        CompletableFuture<SponsorBlockSegment[]> result = downloader.start(50);
        assertTrue(downloader.cancelled.await(5, TimeUnit.SECONDS));
        downloader.respond();
        assertTrue(result.isCancelled());
    }
}
