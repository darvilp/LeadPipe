package org.schabi.newpipe.player.helper;

import static android.media.AudioManager.AUDIOFOCUS_GAIN;
import static android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Build;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.exoplayer2.ExoPlayer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

@RunWith(AndroidJUnit4.class)
public class AudioReactorTest {
    private static final float TOLERANCE = 0.001f;

    private ExoPlayer player;
    private AudioReactor reactor;

    @Before
    public void setUp() {
        onMain(() -> {
            final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            player = new ExoPlayer.Builder(context).build();
            reactor = new AudioReactor(context, player);
        });
    }

    @After
    public void tearDown() {
        onMain(() -> {
            reactor.dispose();
            player.release();
        });
    }

    @Test
    public void aFocusGainAloneLeavesVolumeAndPlaybackIntentAlone() {
        onMain(() -> {
            player.setVolume(0.6f);
            reactor.onAudioFocusChange(AUDIOFOCUS_GAIN);
            assertEquals(0.6f, player.getVolume(), TOLERANCE);
            assertFalse(player.getPlayWhenReady());
        });
    }

    @Test
    public void onlyLegacyAndroidDucksThePlayerAndRepeatedPromptsDoNotStack() {
        onMain(() -> {
            player.setVolume(0.5f);
            // On Oreo and later, Android attenuates the output outside ExoPlayer.
            final float duringPrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? 0.5f : 0.1f;
            reactor.onAudioFocusChange(AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
            assertEquals(duringPrompt, player.getVolume(), TOLERANCE);
            reactor.onAudioFocusChange(AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
            assertEquals(duringPrompt, player.getVolume(), TOLERANCE);
            reactor.onAudioFocusChange(AUDIOFOCUS_GAIN);
            assertEquals(0.5f, player.getVolume(), TOLERANCE);
            final String trace = AudioPlaybackDiagnostics.copyableTrace();
            assertTrue(trace.contains("focus callback=-3"));
            assertTrue(trace.contains("focus callback=1"));
        });
    }

    @Test
    public void volumeChangeDuringPromptSurvivesFocusGain() {
        onMain(() -> {
            player.setVolume(0.5f);
            reactor.onAudioFocusChange(AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
            player.setVolume(0.7f);
            reactor.onAudioFocusChange(AUDIOFOCUS_GAIN);
            assertEquals(0.7f, player.getVolume(), TOLERANCE);
        });
    }

    @Test
    public void mutedPlaybackStaysMutedAcrossDuckingAndGain() {
        onMain(() -> {
            player.setVolume(0.0f);
            reactor.onAudioFocusChange(AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
            assertEquals(0.0f, player.getVolume(), TOLERANCE);
            reactor.onAudioFocusChange(AUDIOFOCUS_GAIN);
            assertEquals(0.0f, player.getVolume(), TOLERANCE);

            player.setVolume(1.0f);
            reactor.onAudioFocusChange(AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
            player.setVolume(0.0f);
            reactor.onAudioFocusChange(AUDIOFOCUS_GAIN);
            assertEquals(0.0f, player.getVolume(), TOLERANCE);
        });
    }

    private static void onMain(final Runnable runnable) {
        final FutureTask<Void> task = new FutureTask<>(runnable, null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task);
        try {
            task.get();
        } catch (final ExecutionException e) {
            throw new AssertionError(e.getCause());
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
