package org.schabi.newpipe.player.helper;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media.AudioAttributesCompat;
import androidx.media.AudioFocusRequestCompat;
import androidx.media.AudioManagerCompat;
import androidx.preference.PreferenceManager;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.analytics.AnalyticsListener;
import com.google.android.exoplayer2.audio.AudioAttributes;

import org.schabi.newpipe.BuildConfig;
import org.schabi.newpipe.R;
import org.schabi.newpipe.player.PlayerServiceForAuto;
import org.schabi.newpipe.util.DeviceUtils;

public class AudioReactor implements AudioManager.OnAudioFocusChangeListener, AnalyticsListener {

    private static final String TAG = "AudioFocusReactor";

    private static final float DUCK_AUDIO_TO = .2f;

    private static final int FOCUS_GAIN_TYPE = AudioManagerCompat.AUDIOFOCUS_GAIN;
    private static final int STREAM_TYPE = AudioManager.STREAM_MUSIC;

    private final ExoPlayer player;
    private final Context context;
    private final AudioManager audioManager;
    private final boolean carPlayer;

    private final AudioFocusRequestCompat request;
    @Nullable private final AudioPlaybackDiagnostics diagnostics;
    @Nullable private Float volumeBeforeDucking;
    private boolean pausedForTransientLoss;
    private boolean hasAudioFocus;

    public AudioReactor(@NonNull final Context context,
                        @NonNull final ExoPlayer player) {
        this.player = player;
        this.context = context;
        this.carPlayer = context instanceof PlayerServiceForAuto;
        this.audioManager = ContextCompat.getSystemService(context, AudioManager.class);
        player.addAnalyticsListener(this);

        final var builder = new AudioFocusRequestCompat.Builder(FOCUS_GAIN_TYPE)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(this);
        if (carPlayer) {
            // Keep the actual output and the focus request on the same media stream.
            // AudioReactor owns focus, so ExoPlayer must not issue a second request.
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(), false);
            builder.setAudioAttributes(new AudioAttributesCompat.Builder()
                    .setUsage(AudioAttributesCompat.USAGE_MEDIA)
                    .setContentType(AudioAttributesCompat.CONTENT_TYPE_MUSIC)
                    .build());
        }
        request = builder.build();
        diagnostics = BuildConfig.DEBUG
                ? new AudioPlaybackDiagnostics(player, audioManager, context.getClass().getSimpleName())
                : null;
    }

    public void dispose() {
        abandonAudioFocus();
        if (diagnostics != null) {
            diagnostics.dispose();
        }
        player.removeAnalyticsListener(this);
        notifyAudioSessionUpdate(false, player.getAudioSessionId());
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Audio Manager
    //////////////////////////////////////////////////////////////////////////*/

    /** Returns false only when Android rejected a requested focus gain. */
    public boolean requestAudioFocus() {
        if (carPlayer && hasAudioFocus) {
            // Rebuffering or changing tracks must not take focus back during navigation prompts.
            return true;
        }
        final var prefs = PreferenceManager.getDefaultSharedPreferences(context);
        final boolean requireFocus = prefs.getBoolean(
                context.getString(R.string.require_audio_focus_key), true);
        final boolean carFocus = carPlayer && DeviceUtils.isUsingFromAndroidAuto()
                && prefs.getBoolean(context.getString(R.string.android_auto_audio_focus_key),
                        context.getResources().getBoolean(R.bool.android_auto_audio_focus_default));
        if (!requireFocus && !carFocus) {
            logPlayback("focus request skipped by setting");
            return true;
        }

        final int result = AudioManagerCompat.requestAudioFocus(audioManager, request);
        logPlayback("focus request result=" + result);
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (hasAudioFocus) {
            pausedForTransientLoss = false;
            restoreDuckedVolume();
        }
        return hasAudioFocus;
    }

    /** A transient interruption also pauses ExoPlayer. Keep its pending gain callback. */
    public void abandonAudioFocusIfHeld() {
        if (hasAudioFocus) {
            abandonAudioFocus();
        }
    }

    public void abandonAudioFocus() {
        hasAudioFocus = false;
        final int result = AudioManagerCompat.abandonAudioFocusRequest(audioManager, request);
        pausedForTransientLoss = false;
        restoreDuckedVolume();
        logPlayback("focus abandon result=" + result);
    }

    public int getVolume() {
        return audioManager.getStreamVolume(STREAM_TYPE);
    }

    public void setVolume(final int volume) {
        audioManager.setStreamVolume(STREAM_TYPE, volume, 0);
    }

    public int getMaxVolume() {
        return AudioManagerCompat.getStreamMaxVolume(audioManager, STREAM_TYPE);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // AudioFocus
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onAudioFocusChange(final int focusChange) {
        Log.d(TAG, "onAudioFocusChange() called with: focusChange = [" + focusChange + "]");
        logPlayback("focus callback=" + focusChange);
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                onAudioFocusGain();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                // Android 8+ ducks and restores media output independently of player volume.
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    duckVolume();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                hasAudioFocus = false;
                pausedForTransientLoss = false;
                player.pause();
                restoreDuckedVolume();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                hasAudioFocus = false;
                pausedForTransientLoss |= player.getPlayWhenReady();
                player.pause();
                break;
            default:
                break;
        }
    }

    private void onAudioFocusGain() {
        restoreDuckedVolume();
        final boolean shouldResume = pausedForTransientLoss;
        pausedForTransientLoss = false;
        if (shouldResume && PlayerHelper.isResumeAfterAudioFocusGain(context)) {
            hasAudioFocus = true;
            player.play();
        } else if (shouldResume && carPlayer) {
            abandonAudioFocus();
        }
    }

    private void duckVolume() {
        final float volume = player.getVolume();
        if (volumeBeforeDucking == null && volume > 0f) {
            volumeBeforeDucking = volume;
            player.setVolume(volume * DUCK_AUDIO_TO);
        }
    }

    private void restoreDuckedVolume() {
        final Float volume = volumeBeforeDucking;
        volumeBeforeDucking = null;
        // Keep any volume or mute change made while audio focus was elsewhere.
        if (volume != null && player.getVolume() == volume * DUCK_AUDIO_TO) {
            player.setVolume(volume);
        }
    }

    private void logPlayback(final String event) {
        if (diagnostics != null) {
            diagnostics.snapshot(event);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Audio Processing
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onAudioSessionIdChanged(@NonNull final EventTime eventTime,
                                        final int audioSessionId) {
        notifyAudioSessionUpdate(true, audioSessionId);
    }
    private void notifyAudioSessionUpdate(final boolean active, final int audioSessionId) {
        if (!PlayerHelper.isUsingDSP()) {
            return;
        }
        final Intent intent = new Intent(active
                ? AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
                : AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        intent.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId);
        intent.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.getPackageName());
        context.sendBroadcast(intent);
    }
}
