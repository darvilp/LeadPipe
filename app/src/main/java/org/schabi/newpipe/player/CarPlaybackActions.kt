package org.schabi.newpipe.player

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.support.v4.media.session.PlaybackStateCompat.CustomAction
import androidx.preference.PreferenceManager
import com.google.android.exoplayer2.Player as ExoPlayer
import com.google.android.exoplayer2.ext.mediasession.MediaSessionConnector.CustomActionProvider
import org.schabi.newpipe.R
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.mediasession.MediaSessionCallback
import org.schabi.newpipe.player.playback.PlayerMediaSession

/** Android Auto can render the first custom action beside transport controls when space permits. */
internal object CarPlaybackActions {
    // AndroidX MediaConstants and CommandButton wire values for legacy PlaybackStateCompat.
    // Cars without Media3 icon support still receive a vector drawable.
    private const val ICON_COMPAT = "androidx.media3.session.EXTRAS_KEY_COMMAND_BUTTON_ICON_COMPAT"
    private const val ICON_SHUFFLE_OFF = 0xfe044
    private const val ICON_SHUFFLE_ON = 0xe043

    fun shuffleButton(context: Context, shuffled: Boolean): CustomAction {
        val label = if (shuffled) R.string.exo_controls_shuffle_on_description
            else R.string.exo_controls_shuffle_off_description
        val icon = if (shuffled) R.drawable.exo_controls_shuffle_on else R.drawable.exo_controls_shuffle_off
        return CustomAction.Builder(PlayerService.ACTION_SHUFFLE, context.getString(label), icon)
            .setExtras(Bundle().apply {
                putInt(ICON_COMPAT, if (shuffled) ICON_SHUFFLE_ON else ICON_SHUFFLE_OFF)
            }).build()
    }

    @JvmStatic
    fun shuffle(context: Context) = object : CustomActionProvider {
        override fun getCustomAction(player: ExoPlayer) = shuffleButton(context, player.shuffleModeEnabled)

        override fun onCustomAction(player: ExoPlayer, action: String, extras: Bundle?) {
            if (action == PlayerService.ACTION_SHUFFLE) player.shuffleModeEnabled = !player.shuffleModeEnabled
        }
    }

    @JvmStatic
    fun observeLayout(context: Context, refresh: Runnable): Runnable {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val shuffle = context.getString(R.string.android_auto_prioritize_shuffle_key)
        val seek = context.getString(R.string.seek_on_media_button_events_key)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == shuffle || key == seek) refresh.run()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return Runnable { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    @JvmStatic
    fun prioritizeShuffle(context: Context) = !PlayerHelper.getSeekInsteadOfSkip(context) &&
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(R.string.android_auto_prioritize_shuffle_key), false)

    @JvmStatic
    fun previous(context: Context, callback: MediaSessionCallback) = object : CustomActionProvider {
        override fun getCustomAction(player: ExoPlayer): CustomAction? {
            if (!prioritizeShuffle(context)) return null
            return CustomAction.Builder(
                PlayerService.ACTION_PLAY_PREVIOUS, context.getString(R.string.previous), R.drawable.ic_previous
            ).build()
        }

        override fun onCustomAction(player: ExoPlayer, action: String, extras: Bundle?) {
            if (action == PlayerService.ACTION_PLAY_PREVIOUS) callback.playPrevious()
        }
    }

    const val SPEED = "org.schabi.newpipe.action.CAR_SPEED"
    private val speeds = listOf(1f, 1.25f, 1.5f, 1.75f, 2f)

    internal fun nextSpeed(speed: Float) = speeds.firstOrNull { it > speed } ?: speeds.first()

    @JvmStatic
    fun speed(context: Context, callback: MediaSessionCallback) = object : CustomActionProvider {
        private fun musicPlayer() = (callback as? PlayerMediaSession)?.player
            ?.takeIf { it.playQueue?.isMusicMode == true }

        override fun getCustomAction(player: ExoPlayer): CustomAction? {
            val speed = musicPlayer()?.playbackSpeed ?: return null
            val icon = when (speed) {
                1f -> R.drawable.ic_car_speed_100
                1.25f -> R.drawable.ic_car_speed_125
                1.5f -> R.drawable.ic_car_speed_150
                1.75f -> R.drawable.ic_car_speed_175
                2f -> R.drawable.ic_car_speed_200
                else -> R.drawable.ic_timer
            }
            val label = context.getString(R.string.car_speed, speed.toString().removeSuffix(".0"))
            return CustomAction.Builder(SPEED, label, icon).build()
        }

        override fun onCustomAction(player: ExoPlayer, action: String, extras: Bundle?) {
            if (action != SPEED) return
            musicPlayer()?.let { it.playbackSpeed = nextSpeed(it.playbackSpeed) }
        }
    }

    @JvmStatic
    fun repeat(context: Context) = object : CustomActionProvider {
        override fun getCustomAction(player: ExoPlayer): CustomAction {
            val icon = when (player.repeatMode) {
                ExoPlayer.REPEAT_MODE_ONE -> R.drawable.exo_controls_repeat_one
                ExoPlayer.REPEAT_MODE_ALL -> R.drawable.exo_controls_repeat_all
                else -> R.drawable.exo_controls_repeat_off
            }
            return CustomAction.Builder(
                PlayerService.ACTION_REPEAT, context.getString(R.string.notification_action_repeat), icon
            ).build()
        }

        override fun onCustomAction(player: ExoPlayer, action: String, extras: Bundle?) {
            if (action != PlayerService.ACTION_REPEAT) return
            val current = RepeatShuffleController.fromExoPlayerRepeatMode(player.repeatMode)
            player.repeatMode = RepeatShuffleController.toExoPlayerRepeatMode(PlayerHelper.nextRepeatMode(current))
        }
    }
}
