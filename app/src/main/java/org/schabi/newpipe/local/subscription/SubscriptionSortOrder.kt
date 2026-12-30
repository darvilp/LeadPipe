package org.schabi.newpipe.local.subscription

import android.content.Context
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.local.subscription.item.ChannelItem

internal enum class SubscriptionSortOrder(@StringRes private val title: Int) {
    NAME(R.string.sort_name_ascending),
    NAME_DESC(R.string.sort_name_descending),
    SUBSCRIBERS(R.string.subscription_sort_subscribers),
    FEWEST(R.string.subscription_sort_fewest),
    RECENTLY_ADDED(R.string.subscription_sort_recently_added);

    fun sort(channels: List<ChannelItem>) = sort(channels, { it.infoItem.subscriberCount }, { it.id })

    // Room supplies name order. Stable count sorts preserve that order for ties.
    fun <T> sort(rows: List<T>, subscribers: (T) -> Long?, id: (T) -> Long): List<T> = when (this) {
        NAME -> rows
        NAME_DESC -> rows.asReversed()
        SUBSCRIBERS -> rows.sortedByDescending { subscribers(it)?.coerceAtLeast(-1L) ?: -1L }
        FEWEST -> rows.sortedBy { subscribers(it)?.takeIf { count -> count >= 0 } ?: Long.MAX_VALUE }
        RECENTLY_ADDED -> rows.sortedByDescending(id)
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
