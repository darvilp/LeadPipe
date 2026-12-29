package org.schabi.newpipe.local.feed

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.schabi.newpipe.database.feed.dao.FeedOrder

/** A view preference, independent of what gets refreshed, saved or notified. */
data class FeedDisplay(val order: FeedOrder = FeedOrder.NEWEST, val perChannel: Int = 0) {
    fun save(context: Context, groupId: Long) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString("feed_order_$groupId", order.name)
            putInt("feed_limit_$groupId", perChannel)
        }
    }

    companion object {
        fun isDisplayKey(key: String) = key.startsWith("feed_order_") || key.startsWith("feed_limit_")

        val limits = listOf(0, 1, 2, 3, 5, 10)

        fun read(context: Context, groupId: Long): FeedDisplay {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val name = prefs.getString("feed_order_$groupId", null)
            return FeedDisplay(
                FeedOrder.entries.find { it.name == name } ?: FeedOrder.NEWEST,
                prefs.getInt("feed_limit_$groupId", 0).takeIf { it in limits } ?: 0
            )
        }
    }
}
