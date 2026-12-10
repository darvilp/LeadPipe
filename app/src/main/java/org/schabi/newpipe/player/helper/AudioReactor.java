package org.schabi.newpipe.player.helper;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media.AudioFocusRequestCompat;
import androidx.media.AudioManagerCompat;
import androidx.preference.PreferenceManager;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.analytics.AnalyticsListener;

import org.schabi.newpipe.BuildConfig;
import org.schabi.newpipe.R;

public class AudioReactor implements AudioManager.OnAudioFocusChangeListener, AnalyticsListener {

    private static final String TAG = "AudioFocusReactor";

    private static final float DUCK_AUDIO_TO = .2f;

    private static final int FOCUS_GAIN_TYPE = AudioManagerCompat.AUDIOFOCUS_GAIN;
    private static final int STREAM_TYPE = AudioManager.STREAM_MUSIC;

    private final ExoPlayer player;
    private final Context context;
    private final AudioManager audioManager;

    private final AudioFocusRequestCompat request;
    @Nullable private final AudioPlaybackDiagnostics diagnostics;
    @Nullable private Float volumeBeforeDucking;
    private boolean pausedForTransientLoss;

    public AudioReactor(@NonNull final Context context,
                        @NonNull final ExoPlayer player) {
        this.player = player;
        this.context = context;
        this.audioManager = ContextCompat.getSystemService(context, AudioManager.class);
        player.addAnalyticsListener(this);

        request = new AudioFocusRequestCompat.Builder(FOCUS_GAIN_TYPE)
                //.setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(this)
                .build();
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

    public void requestAudioFocus() {
        final boolean shouldRequestAudioFocus = PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.require_audio_focus_key), true);
        if (shouldRequestAudioFocus) {
            final int result = AudioManagerCompat.requestAudioFocus(audioManager, request);
            logPlayback("focus request result=" + result);
            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                restoreDuckedVolume();
            }
        } else {
            logPlayback("focus request skipped by setting");
        }
    }

    public void abandonAudioFocus() {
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
                duckVolume();
                break;
            case AudioManager.AUDIOFOCUS_LOSS:
                pausedForTransientLoss = false;
                player.pause();
                restoreDuckedVolume();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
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
            player.play();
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
