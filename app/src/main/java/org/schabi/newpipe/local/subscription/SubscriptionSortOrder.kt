package org.schabi.newpipe.local.subscription

import android.content.Context
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.local.subscription.item.ChannelItem

internal enum class SubscriptionSortOrder(@StringRes private val title: Int) {
    NAME(R.string.sort_name_ascending),
    SUBSCRIBERS(R.string.subscription_sort_subscribers),
    RECENTLY_ADDED(R.string.subscription_sort_recently_added);

    fun sort(channels: List<ChannelItem>): List<ChannelItem> = when (this) {
        // The subscription queries already sort by name, including the tie order for counts.
        NAME -> channels
        SUBSCRIBERS -> channels.sortedByDescending { it.infoItem.subscriberCount.coerceAtLeast(-1L) }
        RECENTLY_ADDED -> channels.sortedByDescending { it.id }
    }

    companion object {
        fun current(context: Context): SubscriptionSortOrder {
            val key = context.getString(R.string.subscription_sort_order_key)
            val saved = PreferenceManager.getDefaultSharedPreferences(context).getString(key, null)
            return entries.firstOrNull { it.name == saved } ?: NAME
        }

        fun showDialog(context: Context, onChange: () -> Unit) {
            val selected = current(context)
            val choices = entries.map { context.getString(it.title) }.toTypedArray()
            AlertDialog.Builder(context)
                .setTitle(R.string.subscription_sort_title)
                .setSingleChoiceItems(choices, selected.ordinal) { dialog, index ->
                    dialog.dismiss()
                    val order = entries[index]
                    if (order != selected) {
                        val key = context.getString(R.string.subscription_sort_order_key)
                        PreferenceManager.getDefaultSharedPreferences(context)
                            .edit().putString(key, order.name).apply()
                        onChange()
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }
}
