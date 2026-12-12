package org.schabi.newpipe.local

import android.content.Context
import android.content.res.ColorStateList
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.TextViewCompat
import org.schabi.newpipe.R
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.util.ThemeHelper

/** The count badge is a mode button only on saved playlist rows. */
class PlaylistModeToggle(
    private val item: PlaylistLocalItem,
    val music: Boolean,
    val enabled: Boolean,
) {
    val icon = if (music) R.drawable.ic_music_note else R.drawable.ic_tv
    val tint = if (music) R.color.playlist_music_note else R.color.duration_text_color

    fun label(context: Context): String = context.getString(
        if (music) R.string.playlist_switch_to_video else R.string.playlist_switch_to_music,
        item.orderingName.orEmpty(),
    )

    fun toggle(context: Context) {
        if (enabled) MusicPlaylists.toggle(context, item)
    }

    fun bind(badge: TextView) {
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
