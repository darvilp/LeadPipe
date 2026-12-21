package org.schabi.newpipe.database.subscription

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import org.schabi.newpipe.database.AppDatabase
import java.util.concurrent.Callable

/** Independent of ownership, channel metadata and group membership. */
@Entity(
    tableName = "feed_refresh_pauses",
    primaryKeys = ["subscription_id"],
    foreignKeys = [ForeignKey(
        entity = SubscriptionEntity::class,
        parentColumns = ["uid"],
        childColumns = ["subscription_id"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class FeedRefreshPause(@ColumnInfo(name = "subscription_id") val subscriptionId: Long)

data class ChannelSettings(
    @Embedded val channel: SubscriptionEntity,
    val refreshEnabled: Boolean,
    // Include the bell in equality even though SubscriptionEntity.equals omits it.
    val alertsEnabled: Boolean
)

/** Apply only edited fields, using the current rows inside the same transaction as the baseline change. */
class ChannelSettingsStore(private val db: AppDatabase) {
    private val dao = db.subscriptionDAO()

    fun save(refresh: Map<Long, Boolean>, alerts: Map<Long, Boolean>) {
        db.runInTransaction {
            (refresh.keys + alerts.keys).chunked(800).forEach { ids ->
                val current = dao.settingsForIds(ids)
                val changed = current.filter { it.channel.uid in refresh && refresh[it.channel.uid] != it.refreshEnabled }
                val paused = changed.filter { it.refreshEnabled }.map { FeedRefreshPause(it.channel.uid) }
                val resumed = changed.filterNot { it.refreshEnabled }.map { it.channel.uid }
                if (paused.isNotEmpty()) dao.pause(paused)
                if (resumed.isNotEmpty()) dao.resume(resumed)

                val reset = mutableSetOf<Long>()
                for ((enabled, channels) in current.filter {
                    it.channel.uid in alerts && alerts[it.channel.uid] != it.alertsEnabled
                }.groupBy { alerts.getValue(it.channel.uid) }) {
                    val mode = if (enabled) NotificationMode.ENABLED else NotificationMode.DISABLED
                    val changedIds = channels.map { it.channel.uid }
                    dao.setNotificationMode(changedIds, mode)
                    reset.addAll(changedIds)
                }
                // Re-establish a silent first successful page after a pause. Keep known URLs.
                changed.filter { !it.refreshEnabled && it.alertsEnabled }.forEach { reset.add(it.channel.uid) }
                if (reset.isNotEmpty()) db.streamNotificationHistoryDao().resetBaselines(reset.toList())
            }
        }
    }

    /** Read inside the serialized write so two quick taps always cancel each other out. */
    fun toggle(id: Long): Boolean? = db.runInTransaction(Callable {
        val current = dao.settingsForIds(listOf(id)).firstOrNull() ?: return@Callable null
        val enabled = !current.refreshEnabled
        save(mapOf(id to enabled), emptyMap())
        enabled
    })
}
