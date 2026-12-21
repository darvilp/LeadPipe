package org.schabi.newpipe.database.feed

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import org.schabi.newpipe.database.subscription.SubscriptionEntity

// Feed rows are a replaceable snapshot. Keep the stream identity even after orphan cleanup.
// The subscription already identifies the service. Do not retain stream metadata or titles.
@Entity(
    tableName = "stream_notification_history",
    primaryKeys = ["subscription_id", "stream_url"],
    indices = [Index("seen_at")],
    foreignKeys = [ForeignKey(
        entity = SubscriptionEntity::class,
        parentColumns = ["uid"],
        childColumns = ["subscription_id"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class StreamNotificationHistory(
    @ColumnInfo(name = "subscription_id") val subscriptionId: Long,
    @ColumnInfo(name = "stream_url") val url: String,
    @ColumnInfo(name = "seen_at") val seenAt: Long?
)

@Dao
abstract class StreamNotificationHistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract fun insert(entries: List<StreamNotificationHistory>): List<Long>

    @Query("SELECT EXISTS(SELECT 1 FROM stream_notification_history WHERE subscription_id = :id AND stream_url = '')")
    protected abstract fun initialized(id: Long): Boolean

    @Query("DELETE FROM stream_notification_history WHERE subscription_id = :id AND stream_url = ''")
    abstract fun resetBaseline(id: Long)

    @Query("DELETE FROM stream_notification_history WHERE subscription_id IN (:ids) AND stream_url = ''")
    abstract fun resetBaselines(ids: List<Long>)

    @Query("DELETE FROM stream_notification_history WHERE stream_url = ''")
    abstract fun resetAllBaselines()

    @Query("DELETE FROM stream_notification_history WHERE seen_at < :before")
    abstract fun prune(before: Long)

    /**
     * Return only URLs claimed for the first time after a successful baseline. An empty URL
     * with no expiry marks initialization, even for a channel with no uploads. Partial pages
     * can record known items but cannot finish initialization.
     */
    @Transaction
    open fun record(id: Long, urls: List<String>, complete: Boolean, now: Long): Set<String> {
        val ready = initialized(id)
        val entries = urls.filter { it.isNotEmpty() }.map { StreamNotificationHistory(id, it, now) }
        val inserted = insert(entries)
        if (!ready) {
            if (complete) insert(listOf(StreamNotificationHistory(id, "", null)))
            return emptySet()
        }
        return entries.indices.filter { inserted[it] != -1L }.mapTo(hashSetOf()) { entries[it].url }
    }
}
