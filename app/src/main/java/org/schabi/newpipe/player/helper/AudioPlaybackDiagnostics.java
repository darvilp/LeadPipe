package org.schabi.newpipe.player.helper;

import android.media.AudioAttributes;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.analytics.AnalyticsListener;

import org.schabi.newpipe.BuildConfig;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A bounded, in-memory trace for debug builds. Log only state and device types. */
public final class AudioPlaybackDiagnostics implements AnalyticsListener {
    private static final String TAG = "LeadPipeAudio";
    private static final int MAX_ENTRIES = 360;
    private static final long SAMPLE_INTERVAL_MS = 5_000;
    private static final ArrayDeque<String> ENTRIES = new ArrayDeque<>();
    private static final AudioAttributes MEDIA = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();

    private final ExoPlayer player;
    private final AudioManager audioManager;
    private final Handler handler;
    private final String session;
    private final Runnable sample = this::sampleWhilePlaying;
    private final AudioDeviceCallback deviceCallback = new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(final AudioDeviceInfo[] devices) {
            logDeviceChange("output attached", devices);
        }

        @Override
        public void onAudioDevicesRemoved(final AudioDeviceInfo[] devices) {
            logDeviceChange("output detached", devices);
        }
    };

    AudioPlaybackDiagnostics(final ExoPlayer player, final AudioManager audioManager,
                             final String owner) {
        this.player = player;
        this.audioManager = audioManager;
        this.handler = new Handler(player.getApplicationLooper());
        this.session = owner + "#" + Integer.toHexString(System.identityHashCode(player));

        player.addAnalyticsListener(this);
        audioManager.registerAudioDeviceCallback(deviceCallback, handler);
        snapshot("player created");
        scheduleSample();
    }

    void dispose() {
        handler.removeCallbacks(sample);
        audioManager.unregisterAudioDeviceCallback(deviceCallback);
        player.removeAnalyticsListener(this);
        snapshot("player disposed");
    }

    @Override
    public void onEvents(@NonNull final Player eventPlayer, @NonNull final Events events) {
        if (events.containsAny(AnalyticsListener.EVENT_PLAYBACK_STATE_CHANGED,
                AnalyticsListener.EVENT_PLAY_WHEN_READY_CHANGED,
                AnalyticsListener.EVENT_IS_PLAYING_CHANGED,
                AnalyticsListener.EVENT_MEDIA_ITEM_TRANSITION,
                AnalyticsListener.EVENT_VOLUME_CHANGED,
                AnalyticsListener.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED)) {
            snapshot("player state");
        }
        if (events.contains(AnalyticsListener.EVENT_IS_PLAYING_CHANGED)) {
            scheduleSample();
        }
    }

    @Override
    public void onPlayWhenReadyChanged(@NonNull final EventTime eventTime,
                                       final boolean playWhenReady, final int reason) {
        record(session + " playWhenReady=" + playWhenReady + " reason=" + reason);
    }

    @Override
    public void onAudioUnderrun(@NonNull final EventTime eventTime, final int bufferSize,
                                final long bufferSizeMs, final long elapsedSinceLastFeedMs) {
        snapshot("audio underrun bufferBytes=" + bufferSize + " bufferMs=" + bufferSizeMs
                + " feedGapMs=" + elapsedSinceLastFeedMs);
    }

    @Override
    public void onAudioSinkError(@NonNull final EventTime eventTime, @NonNull final Exception error) {
        snapshot("audio sink error=" + error.getClass().getSimpleName());
    }

    @Override
    public void onPlayerError(@NonNull final EventTime eventTime,
                              @NonNull final PlaybackException error) {
        snapshot("player error=" + error.getErrorCodeName());
    }

    private void scheduleSample() {
        handler.removeCallbacks(sample);
        if (player.isPlaying()) {
            handler.postDelayed(sample, SAMPLE_INTERVAL_MS);
        }
    }

    private void sampleWhilePlaying() {
        if (player.isPlaying()) {
            snapshot("playing");
            handler.postDelayed(sample, SAMPLE_INTERVAL_MS);
        }
    }

    private void logDeviceChange(final String event, final AudioDeviceInfo[] devices) {
        final String types = deviceTypes(Arrays.stream(devices));
        if (!types.isEmpty()) {
            snapshot(event + "=" + types);
        }
    }

    void snapshot(final String event) {
        final String output;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            output = " expectedMediaOutputs="
                    + deviceTypes(audioManager.getAudioDevicesForAttributes(MEDIA).stream());
        } else {
            output = " availableOutputs="
                    + deviceTypes(Arrays.stream(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)));
        }
        record(session + " " + event + " state=" + player.getPlaybackState()
                + " readyToPlay=" + player.getPlayWhenReady() + " playing=" + player.isPlaying()
                + " suppression=" + player.getPlaybackSuppressionReason()
                + " posMs=" + player.getCurrentPosition() + " bufferedMs=" + player.getBufferedPosition()
                + " volume=" + player.getVolume() + " systemMediaVolume="
                + audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) + output);
    }

    private static String deviceTypes(final Stream<AudioDeviceInfo> devices) {
        return devices.filter(AudioDeviceInfo::isSink).map(AudioDeviceInfo::getType)
                .distinct().sorted().map(String::valueOf).collect(Collectors.joining(","));
    }

    public static synchronized void record(final String event) {
        if (BuildConfig.DEBUG) {
            if (ENTRIES.size() == MAX_ENTRIES) {
                ENTRIES.removeFirst();
            }
            ENTRIES.addLast(Instant.now() + " " + event);
            Log.d(TAG, event);
        }
    }

    public static synchronized String copyableTrace() {
        return "LeadPipe " + BuildConfig.VERSION_NAME + " audio diagnostics (UTC)\n"
                + String.join("\n", ENTRIES);
    }
}
