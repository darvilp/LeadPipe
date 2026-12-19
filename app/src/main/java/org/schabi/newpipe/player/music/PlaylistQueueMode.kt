package org.schabi.newpipe.player.music

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.ViewCompat
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.PlaylistControlBinding

/** A choice on the open playlist takes precedence over its bookmark and entry point. */
class PlaylistQueueMode {
    private var choice: Boolean? = null
    var pinned = false

    @JvmOverloads
    fun isMusic(openedInMusic: Boolean = false) = choice ?: (openedInMusic || pinned)

    fun save(out: Bundle) {
        choice?.let { out.putBoolean(MusicMode.ARG_ENABLED, it) }
    }

    fun restore(state: Bundle?) {
        choice = state?.takeIf { it.containsKey(MusicMode.ARG_ENABLED) }
            ?.getBoolean(MusicMode.ARG_ENABLED)
    }

    fun bind(count: TextView, controls: PlaylistControlBinding, music: Boolean, refresh: Runnable) {
        val icon = if (music) R.drawable.ic_music_note else R.drawable.ic_tv
        count.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        val action = count.context.getString(
            if (music) R.string.playlist_use_video_queue else R.string.playlist_use_music_queue,
        )
        // Keep the count and duration available to TalkBack as pages are loaded.
        ViewCompat.setStateDescription(count, action)
        TooltipCompat.setTooltipText(count, action)
        count.setOnClickListener {
            choice = !music
            refresh.run()
        }

        controls.playlistCtrlPlayBgLabel.apply {
            setText(if (music) R.string.notification_action_shuffle else R.string.controls_background_title)
            setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (music) R.drawable.ic_shuffle else R.drawable.ic_headset, 0, 0, 0,
            )
        }
    }
}
