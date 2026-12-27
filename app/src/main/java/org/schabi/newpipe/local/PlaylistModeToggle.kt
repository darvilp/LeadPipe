package org.schabi.newpipe.local

import android.content.Context
import android.content.res.ColorStateList
import android.widget.TextView
import android.widget.ProgressBar
import android.view.View
import androidx.core.view.isVisible
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import org.schabi.newpipe.R
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.util.ThemeHelper

/** The count badge is a mode button only on saved playlist rows. */
class PlaylistModeToggle(
    private val item: PlaylistLocalItem,
    val music: Boolean,
    val enabled: Boolean,
    watched: Int? = null,
) {
    private val count = (item as? PlaylistMetadataEntry)?.streamCount
    private val completed = if (!music && count != null && count > 0) watched?.toLong()?.coerceIn(0, count) else null
    val progress = if (completed != null && count != null) completed.toFloat() / count else null

    fun countText(context: Context): String? = count?.let {
        if (completed == null) Localization.localizeStreamCountMini(context, it)
        else context.getString(R.string.playlist_progress_fraction, completed, it)
    }

    val icon = when {
        music -> R.drawable.ic_music_note
        completed != null && completed == count -> R.drawable.ic_done
        else -> R.drawable.ic_tv
    }
    val tint = if (music) R.color.playlist_music_note else R.color.duration_text_color

    fun label(context: Context): String = context.getString(
        if (music) R.string.playlist_switch_to_video else R.string.playlist_switch_to_music,
        item.orderingName.orEmpty(),
    )

    fun toggle(context: Context) {
        if (enabled) MusicPlaylists.toggle(context, item)
    }

    fun bind(root: View) {
        val badge = root.findViewById<TextView>(R.id.itemStreamCountView)
        countText(root.context)?.let { badge.text = it }
        root.findViewById<ProgressBar>(R.id.playlistWatchedBar)?.apply {
            isVisible = this@PlaylistModeToggle.progress != null
            max = 1000
            progress = ((this@PlaylistModeToggle.progress ?: 0f) * max).toInt()
        }
        badge.setCompoundDrawablesRelativeWithIntrinsicBounds(0, icon, 0, 0)
        TextViewCompat.setCompoundDrawableTintList(
            badge, ColorStateList.valueOf(ContextCompat.getColor(badge.context, tint)),
        )
        badge.setOnClickListener(null)
        badge.isClickable = enabled
        badge.isFocusable = enabled
        val action = if (enabled) label(badge.context) else null
        badge.contentDescription = action?.let {
            badge.context.getString(R.string.music_pin_label, it, badge.text)
        }
        TooltipCompat.setTooltipText(badge, action)
        if (enabled) {
            badge.foreground = ThemeHelper.resolveDrawable(badge.context, android.R.attr.selectableItemBackground)
            badge.setOnClickListener { toggle(it.context) }
        } else {
            badge.foreground = null
        }
    }
}
