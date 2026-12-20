package org.schabi.newpipe.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Service;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.os.IBinder;
import android.view.View;
import android.view.LayoutInflater;
import android.view.ContextThemeWrapper;

import org.schabi.newpipe.databinding.PlayerBinding;
import org.schabi.newpipe.util.ThemeHelper;

import androidx.preference.PreferenceManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.source.SilenceMediaSource;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockAction;
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockCategory;
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockSegment;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.local.sponsorblock.SponsorBlockChannel;
import org.schabi.newpipe.player.mediaitem.ItemKeys;
import org.schabi.newpipe.player.mediasession.PlayerServiceInterface;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Offline integration checks: real ExoPlayer audio, synthetic queue, no service or extractor. */
@RunWith(AndroidJUnit4.class)
public class SponsorBlockQueueGuardTest {
    private static final String VIDEO_URL = "https://example.invalid/first";
    private Player player;
    private ExoPlayer exoPlayer;
    private SinglePlayQueue queue;

    @Before
    public void setUp() {
        onMain(() -> {
            final Context context = InstrumentationRegistry.getInstrumentation()
                    .getTargetContext();
            final Service service = new LocalService(context);
            final PlayerServiceInterface serviceInterface = (PlayerServiceInterface)
                    Proxy.newProxyInstance(PlayerServiceInterface.class.getClassLoader(),
                            new Class<?>[]{PlayerServiceInterface.class}, (proxy, method, args) -> {
                                if ("getInstance".equals(method.getName())) {
                                    return service;
                                }
                                if ("isLandscape".equals(method.getName())) {
                                    return false;
                                }
                                throw new AssertionError("Unexpected service call: " + method);
                            });
            player = new Player(serviceInterface);
            setField("binding", PlayerBinding.inflate(LayoutInflater.from(
                    new ContextThemeWrapper(context, ThemeHelper.getThemeForService(context, -1)))));
            exoPlayer = new ExoPlayer.Builder(context).build();
            exoPlayer.setVolume(0);
            player.simpleExoPlayer = exoPlayer;
            setField("exoPlayerEventAdapter", new ExoPlayerEventAdapter(player));
            queue = new SinglePlayQueue(Arrays.asList(
                    new StreamInfoItem(0, VIDEO_URL, "First", StreamType.AUDIO_STREAM),
                    new StreamInfoItem(0, "https://example.invalid/second", "Second",
                            StreamType.AUDIO_STREAM)), 0);
            queue.init();
            // The detached view binding follows the normal player cleanup lifecycle.
            // Queue navigation executes on a real Player and a real ExoPlayer.
            setField("playQueue", queue);
            setField("currentItem", queue.getItem());
            setField("currentMetadata", queue.getItem());
        });
    }

    @After
    public void tearDown() {
        onMain(() -> {
            if (player != null) {
                player.destroy();
                ((DefaultTrackSelector) getField("trackSelector")).release();
            } else if (exoPlayer != null) {
                exoPlayer.release();
            }
        });
    }

    @Test
    public void draftPausesAtFirstItemAndExplicitNextReleasesGuard() throws Exception {
        final CountDownLatch pausedAtEnd = new CountDownLatch(1);
        final AtomicReference<PlaybackException> error = new AtomicReference<>();
        onMain(() -> {
            exoPlayer.addListener(new com.google.android.exoplayer2.Player.Listener() {
                @Override
                public void onPlayWhenReadyChanged(final boolean playWhenReady, final int reason) {
                    if (!playWhenReady && reason == com.google.android.exoplayer2.Player
                            .PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                        pausedAtEnd.countDown();
                    }
                }

                @Override
                public void onPlayerError(final PlaybackException playbackError) {
                    error.set(playbackError);
                    pausedAtEnd.countDown();
                }
            });
            exoPlayer.setMediaSources(Arrays.asList(
                    new SilenceMediaSource.Factory().setDurationUs(400_000).createMediaSource(),
                    new SilenceMediaSource.Factory().setDurationUs(400_000).createMediaSource()));
            player.setSponsorBlockEditing(this, VIDEO_URL, true);
            exoPlayer.prepare();
            exoPlayer.play();
        });
        assertTrue("Player did not pause at the end of the first item",
                pausedAtEnd.await(15, TimeUnit.SECONDS));
        if (error.get() != null) {
            throw new AssertionError("Offline silence playback failed", error.get());
        }
        onMain(() -> {
            assertEquals("Automatic playback must stay on the edited item", 0,
                    exoPlayer.getCurrentMediaItemIndex());
            assertFalse(exoPlayer.getPlayWhenReady());
            assertTrue(exoPlayer.getCurrentPosition() >= 350);
            assertEquals(0, queue.getIndex());
            player.setSponsorBlockEditing(this, VIDEO_URL, false);
            assertFalse("Releasing an ended hold must not resume playback",
                    exoPlayer.getPlayWhenReady());
            player.setSponsorBlockEditing(this, VIDEO_URL, true);
            player.playNext();
            assertEquals("Explicit next must still select the successor", 1, queue.getIndex());
            assertFalse(exoPlayer.getPauseAtEndOfMediaItems());
        });
    }

    @Test
    public void noDraftAllowsAutomaticAdvancement() throws Exception {
        final CountDownLatch advanced = new CountDownLatch(1);
        onMain(() -> {
            exoPlayer.addListener(new com.google.android.exoplayer2.Player.Listener() {
                @Override
                public void onMediaItemTransition(final com.google.android.exoplayer2.MediaItem item,
                                                  final int reason) {
                    if (exoPlayer.getCurrentMediaItemIndex() == 1) {
                        advanced.countDown();
                    }
                }
            });
            exoPlayer.setMediaSources(Arrays.asList(
                    new SilenceMediaSource.Factory().setDurationUs(400_000).createMediaSource(),
                    new SilenceMediaSource.Factory().setDurationUs(400_000).createMediaSource()));
            exoPlayer.prepare();
            exoPlayer.play();
        });
        assertTrue("Playback without a draft must reach the successor",
                advanced.await(15, TimeUnit.SECONDS));
    }

    @Test
    public void oldOwnerCannotReleaseNewOwnersGuard() {
        onMain(() -> {
            final Object oldOwner = new Object();
            final Object newOwner = new Object();
            player.setSponsorBlockEditing(oldOwner, VIDEO_URL, true);
            player.setSponsorBlockEditing(newOwner, VIDEO_URL, true);
            player.setSponsorBlockEditing(oldOwner, VIDEO_URL, false);
            assertTrue(exoPlayer.getPauseAtEndOfMediaItems());
            player.setSponsorBlockEditing(newOwner, VIDEO_URL, false);
            assertFalse(exoPlayer.getPauseAtEndOfMediaItems());
        });
    }

    @Test
    public void unrelatedVideoCannotAcquireGuard() {
        onMain(() -> {
            player.setSponsorBlockEditing(this, "https://example.invalid/other", true);
            assertFalse(exoPlayer.getPauseAtEndOfMediaItems());
            player.setSponsorBlockEditing(this, VIDEO_URL, true);
            assertTrue(exoPlayer.getPauseAtEndOfMediaItems());
            player.setSponsorBlockEditing(this, VIDEO_URL, false);
            assertFalse(exoPlayer.getPauseAtEndOfMediaItems());
        });
    }

    @Test
    public void channelExceptionOverridesMusicSkipsAndFollowsPlayingMetadata() {
        onMain(() -> {
            final Context context = player.getContext();
            final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            final String key = context.getString(R.string.sponsor_block_channel_exceptions_key);
            final Set<String> original = prefs.getStringSet(key, null);
            final int[] switches = {R.string.sponsor_block_enable_key,
                    R.string.sponsor_block_skipping_enabled_key,
                    R.string.sponsor_block_show_manual_skip_key};
            final SharedPreferences.Editor restore = prefs.edit().putStringSet(key, original);
            final SharedPreferences.Editor setup = prefs.edit().remove(key);
            for (final int id : switches) {
                final String toggle = context.getString(id);
                if (prefs.contains(toggle)) {
                    restore.putBoolean(toggle, prefs.getBoolean(toggle, false));
                } else {
                    restore.remove(toggle);
                }
                setup.putBoolean(toggle, true);
            }
            try {
                setup.apply();
                queue.withMusicMode();
                final SponsorBlockController controller = player.getSponsorBlockController();
                final StreamInfo first = musicInfo(0, "UC0000000000000000000000");
                final StreamInfo second = musicInfo(1, "UC1111111111111111111111");
                final SponsorBlockChannel channel = SponsorBlockChannel.fromStream(first);
                final View skip = player.getBinding().skipButton;
                setField("currentMetadata", queue.getItem(0).withExtra(ItemKeys.STREAM_INFO, first));
                controller.onMetadataChanged();
                player.setSponsorBlockEditing(this, VIDEO_URL, true);
                skip.setVisibility(View.VISIBLE);
                channel.setExcluded(context, true);
                assertEquals(View.GONE, skip.getVisibility());
                assertTrue(controller.isEditingCurrentVideo());
                assertEquals(1, first.getSponsorBlockSegments().length);
                exoPlayer.seekTo(1500);
                controller.onProgress(1500, false, false, false, false);
                controller.onProgress(1500, false, false, true, false);
                assertEquals(1500, exoPlayer.getCurrentPosition());
                assertEquals(View.GONE, skip.getVisibility());

                setField("currentMetadata", queue.getItem(1).withExtra(ItemKeys.STREAM_INFO, second));
                controller.onMetadataChanged();
                controller.onProgress(1500, false, false, false, false);
                assertEquals(View.VISIBLE, skip.getVisibility());

                setField("currentMetadata", queue.getItem(0).withExtra(ItemKeys.STREAM_INFO, first));
                controller.onMetadataChanged();
                assertEquals(View.GONE, skip.getVisibility());
                channel.setExcluded(context, false);
                controller.onProgress(1500, false, false, false, false);
                assertEquals(View.VISIBLE, skip.getVisibility());
            } finally {
                restore.apply();
            }
        });
    }

    private StreamInfo musicInfo(final int index, final String channelId) {
        final StreamInfo info = new StreamInfo(0, "track" + index, queue.getItem(index).getUrl(),
                "Track");
        info.setUploaderName("Artist");
        info.setUploaderUrl("https://www.youtube.com/channel/" + channelId);
        info.setSponsorBlockSegments(new SponsorBlockSegment[]{
                new SponsorBlockSegment("id", 1000, 3000, SponsorBlockCategory.NON_MUSIC,
                        SponsorBlockAction.SKIP, 0)});
        return info;
    }

    private void setField(final String name, final Object value) {
        try {
            final Object owner = "currentItem".equals(name) || "currentMetadata".equals(name)
                    ? getField("metadataController") : player;
            final Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(owner, value);
        } catch (final ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private Object getField(final String name) {
        try {
            final Field field = Player.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(player);
        } catch (final ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void onMain(final Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }

    private static final class LocalService extends Service {
        LocalService(final Context context) {
            attachBaseContext(context);
        }

        @Override
        public IBinder onBind(final Intent intent) {
            return null;
        }
    }
}
