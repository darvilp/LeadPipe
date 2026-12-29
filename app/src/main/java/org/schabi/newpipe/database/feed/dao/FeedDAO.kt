package org.schabi.newpipe.database.feed.dao

import android.database.Cursor
import org.schabi.newpipe.database.subscription.VISIBLE_SUBSCRIPTIONS
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Maybe
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.feed.model.FeedEntity
import org.schabi.newpipe.database.feed.model.FeedLastUpdatedEntity
import org.schabi.newpipe.database.stream.StreamWithState
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.database.subscription.NotificationMode
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import java.time.OffsetDateTime

// Resolve the sort key before the 500-row limit, using the same value for highlighting.
// Approximate listing dates can drift on every refresh. Use the stable sighting until confirmed.
private const val FEED_DATE = """
    CASE WHEN s.stream_type IN ('LIVE_STREAM', 'AUDIO_LIVE_STREAM')
        THEN COALESCE(f.live_started_at, f.live_first_seen, s.upload_date)
        ELSE s.upload_date END AS feed_date"""

enum class FeedOrder { NEWEST, OLDEST, CHANNEL, SHORTEST, LONGEST }

@Dao
abstract class FeedDAO {
    @Query("DELETE FROM feed")
    abstract fun deleteAll(): Int

    data class Channel(val uid: Long, val name: String)

    @Query(
        """
        SELECT c.uid, COALESCE(NULLIF(c.name, ''), c.url) AS name
        FROM $VISIBLE_SUBSCRIPTIONS c
        WHERE EXISTS (SELECT 1 FROM feed f WHERE f.subscription_id = c.uid)
        ORDER BY name COLLATE NOCASE, c.uid LIMIT :limit OFFSET :offset
        """
    )
    abstract fun cachedChannels(limit: Int, offset: Int): List<Channel>

    data class FeedRow(@Embedded val item: StreamWithState, val subscriptionId: Long)

    // Use the same visibility, group overrides and finished-item test for the phone and car.
    // A stream can have multiple history entries. Joining them would duplicate its feed row.
    @Query(
        """
        SELECT f.stream_id, f.subscription_id, $FEED_DATE
        FROM streams s
        JOIN feed f ON s.uid = f.stream_id
        LEFT JOIN stream_state sst ON s.uid = sst.stream_id
        WHERE f.subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS)
        AND (:channel IS NULL OR f.subscription_id = :channel)
        AND (:groupId = ${FeedGroupEntity.GROUP_ALL_ID} OR EXISTS (
            SELECT 1 FROM feed_group_subscription_join fgs
            JOIN feed_group fg ON fg.uid = fgs.group_id
            WHERE fgs.subscription_id = f.subscription_id AND fgs.group_id = :groupId
            AND (f.content_selection & COALESCE(fgs.content_selection_override, fg.content_selection)) != 0
        ))
        AND (:showPlayed OR sst.stream_id IS NULL
            OR NOT EXISTS (SELECT 1 FROM stream_history sh WHERE sh.stream_id = s.uid)
            OR sst.progress_time < s.duration * 1000 - ${StreamStateEntity.PLAYBACK_FINISHED_END_MILLISECONDS}
            OR sst.progress_time < s.duration * 1000 * 3 / 4
            OR s.stream_type IN ('LIVE_STREAM', 'AUDIO_LIVE_STREAM'))
        ORDER BY
            CASE WHEN :ordering = 'OLDEST' THEN feed_date IS NULL END,
            CASE WHEN :ordering = 'OLDEST' THEN feed_date END ASC,
            CASE WHEN :ordering = 'CHANNEL' THEN s.uploader END COLLATE NOCASE ASC,
            CASE WHEN :ordering IN ('SHORTEST', 'LONGEST') THEN s.duration <= 0 END,
            CASE WHEN :ordering = 'SHORTEST' AND s.duration > 0 THEN s.duration END ASC,
            CASE WHEN :ordering = 'LONGEST' AND s.duration > 0 THEN s.duration END DESC,
            feed_date DESC, s.uploader ASC, s.uid DESC, f.subscription_id ASC
        """
    )
    protected abstract fun orderedLinks(
        groupId: Long, showPlayed: Boolean, ordering: String, channel: Long?
    ): Cursor

    @Query(
        """
        SELECT s.*, sst.progress_time, $FEED_DATE, f.subscription_id AS subscriptionId
        FROM streams s
        JOIN feed f ON s.uid = f.stream_id
        LEFT JOIN stream_state sst ON s.uid = sst.stream_id
        WHERE s.uid IN (:ids)
        """
    )
    protected abstract fun loadRows(ids: Set<Long>): List<FeedRow>

    // Older Android versions lack SQLite window functions. Walk only the ordered keys once,
    // then materialize at most the requested number of streams, even for a very uneven feed.
    @Transaction
    open fun snapshot(
        groupId: Long, showPlayed: Boolean, ordering: FeedOrder, perChannel: Int,
        channel: Long? = null, limit: Int = 500
    ): List<StreamWithState> {
        require(limit in 1..500 && perChannel >= 0)
        val selected = linkedMapOf<Long, Long>()
        val counts = mutableMapOf<Long, Int>()
        orderedLinks(groupId, showPlayed, ordering.name, channel).use { cursor ->
            val streamColumn = cursor.getColumnIndexOrThrow("stream_id")
            val subscriptionColumn = cursor.getColumnIndexOrThrow("subscription_id")
            while (selected.size < limit && cursor.moveToNext()) {
                val stream = cursor.getLong(streamColumn)
                if (stream in selected) continue
                val subscription = cursor.getLong(subscriptionColumn)
                if (perChannel > 0) {
                    val count = counts[subscription] ?: 0
                    if (count >= perChannel) continue
                    counts[subscription] = count + 1
                }
                selected[stream] = subscription
            }
        }
        if (selected.isEmpty()) return emptyList()
        // A shared upload may have different live timestamps for each subscription.
        val rows = loadRows(selected.keys).filter { selected[it.item.stream.uid] == it.subscriptionId }
            .associateBy({ it.item.stream.uid }, { it.item })
        return selected.keys.map { rows.getValue(it) }
    }

    fun getAllStreams(): Maybe<List<StreamWithState>> =
        getAllStreamsForGroup(FeedGroupEntity.GROUP_ALL_ID)

    fun getLiveOrNotPlayedStreams(): Maybe<List<StreamWithState>> =
        getLiveOrNotPlayedStreamsForGroup(FeedGroupEntity.GROUP_ALL_ID)

    fun getLiveOrNotPlayedStreamsForGroup(groupId: Long): Maybe<List<StreamWithState>> =
        Maybe.fromCallable { snapshot(groupId, false, FeedOrder.NEWEST, 0) }

    fun getAllStreamsForGroup(groupId: Long): Maybe<List<StreamWithState>> =
        Maybe.fromCallable { snapshot(groupId, true, FeedOrder.NEWEST, 0) }

    @Query(
        """
        DELETE FROM feed WHERE

        feed.stream_id IN (
            SELECT s.uid FROM streams s

            INNER JOIN feed f
            ON s.uid = f.stream_id

            WHERE s.upload_date < :offsetDateTime
            AND s.stream_type NOT IN ('LIVE_STREAM', 'AUDIO_LIVE_STREAM')
        )
        """
    )
    abstract fun unlinkStreamsOlderThan(offsetDateTime: OffsetDateTime)

    @Query("""
        SELECT f.*, s.service_id AS serviceId, s.url FROM feed f JOIN streams s ON s.uid = f.stream_id
        WHERE f.subscription_id = :subscriptionId AND f.live_first_seen IS NOT NULL
        AND s.stream_type IN ('LIVE_STREAM', 'AUDIO_LIVE_STREAM')
    """)
    abstract fun liveLinks(subscriptionId: Long): List<LiveLink>

    data class LiveLink(@Embedded val link: FeedEntity, val serviceId: Int, val url: String)

    @Query("""
        SELECT f.subscription_id AS subscriptionId, s.uid AS streamId, s.url,
            f.live_first_seen AS firstSeen
        FROM feed f JOIN streams s ON s.uid = f.stream_id
        WHERE f.subscription_id IN (:subscriptionIds) AND s.service_id = :serviceId
        AND f.subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS) AND f.subscription_id NOT IN (SELECT subscription_id FROM feed_refresh_pauses)
        AND s.stream_type = 'LIVE_STREAM'
        AND f.live_first_seen IS NOT NULL AND f.live_started_at IS NULL
    """)
    abstract fun unresolvedLives(subscriptionIds: List<Long>, serviceId: Int): List<UnresolvedLive>

    data class UnresolvedLive(
        val subscriptionId: Long,
        val streamId: Long,
        val url: String,
        val firstSeen: OffsetDateTime
    )

    // A late response cannot revive an archive, a removed link or a later broadcast.
    @Query("""
        UPDATE feed SET live_started_at = :start
        WHERE subscription_id = :subscriptionId AND stream_id = :streamId
        AND live_first_seen = :firstSeen AND live_started_at IS NULL
        AND EXISTS (SELECT 1 FROM streams WHERE uid = :streamId
            AND url = :url AND stream_type = 'LIVE_STREAM')
    """)
    abstract fun setLiveStart(
        subscriptionId: Long,
        streamId: Long,
        url: String,
        firstSeen: OffsetDateTime,
        start: OffsetDateTime
    ): Int

    @Query("DELETE FROM feed WHERE subscription_id = :subscriptionId")
    abstract fun unlinkOldLivestreams(subscriptionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    internal abstract fun replaceLinks(links: List<FeedEntity>)

    @Query("DELETE FROM feed WHERE subscription_id = :subscriptionId AND stream_id IN (:ids)")
    internal abstract fun unlinkStreams(subscriptionId: Long, ids: List<Long>)

    @Query("SELECT * FROM feed WHERE subscription_id = :subscriptionId")
    internal abstract fun linkedItems(subscriptionId: Long): List<FeedEntity>

    @Transaction
    open fun replaceSubscriptionStreams(subscriptionId: Long, links: List<FeedEntity>) {
        if (links.isEmpty()) {
            unlinkOldLivestreams(subscriptionId)
            return
        }

        // A retained link can change tabs or acquire a more accurate live start.
        val previous = linkedItems(subscriptionId).associateBy { it.streamId }.toMutableMap()
        val changed = links.filter { previous.remove(it.streamId) != it }
        previous.keys.chunked(500).forEach { unlinkStreams(subscriptionId, it) }
        if (changed.isNotEmpty()) replaceLinks(changed)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insert(feedEntity: FeedEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    internal abstract fun insertAllInternal(entities: List<FeedEntity>): List<Long>

    @Query(
        """
        UPDATE feed
        SET content_selection = content_selection | :contentSelection
        WHERE stream_id = :streamId AND subscription_id = :subscriptionId
        """
    )
    internal abstract fun addContentSelection(
        streamId: Long,
        subscriptionId: Long,
        contentSelection: Int
    )

    @Transaction
    open fun upsertAll(entities: List<FeedEntity>) {
        val inserted = insertAllInternal(entities)
        entities.forEachIndexed { index, entity ->
            // Only ignored inserts need to merge a second tab into an existing feed link.
            if (inserted[index] == -1L) {
                addContentSelection(
                    entity.streamId,
                    entity.subscriptionId,
                    entity.contentSelection.mask
                )
            }
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract fun setLastUpdatedForSubscription(lastUpdatedEntity: FeedLastUpdatedEntity)

    @Query(
        """
        SELECT MIN(lu.last_updated) FROM feed_last_updated lu

        INNER JOIN feed_group_subscription_join fgs
        ON fgs.subscription_id = lu.subscription_id AND fgs.group_id = :groupId
        WHERE lu.subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS) AND lu.subscription_id NOT IN (SELECT subscription_id FROM feed_refresh_pauses)
        """
    )
    abstract fun oldestSubscriptionUpdate(groupId: Long): Flowable<List<OffsetDateTime>>

    @Query("SELECT MIN(last_updated) FROM feed_last_updated " +
        "WHERE subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS) AND subscription_id NOT IN (SELECT subscription_id FROM feed_refresh_pauses)")
    abstract fun oldestSubscriptionUpdateFromAll(): Flowable<List<OffsetDateTime>>

    @Query("SELECT COUNT(*) FROM feed_last_updated WHERE last_updated IS NULL " +
        "AND subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS) AND subscription_id NOT IN (SELECT subscription_id FROM feed_refresh_pauses)")
    abstract fun notLoadedCount(): Flowable<Long>

    @Query(
        """
        SELECT s.* FROM $VISIBLE_SUBSCRIPTIONS s

        INNER JOIN feed_last_updated lu
        ON s.uid = lu.subscription_id

        WHERE lu.last_updated IS NULL
        AND s.uid NOT IN (SELECT subscription_id FROM feed_refresh_pauses)

        ORDER BY s.name COLLATE NOCASE ASC
        """
    )
    abstract fun getNotLoadedSubscriptions(): List<SubscriptionEntity>

    @Query(
        """
        SELECT COUNT(*) FROM $VISIBLE_SUBSCRIPTIONS s
        
        INNER JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id AND fgs.group_id = :groupId

        LEFT JOIN feed_last_updated lu
        ON s.uid = lu.subscription_id 

        WHERE lu.last_updated IS NULL
        AND s.uid NOT IN (SELECT subscription_id FROM feed_refresh_pauses)
        """
    )
    abstract fun notLoadedCountForGroup(groupId: Long): Flowable<Long>

    @Query(
        """
        SELECT s.* FROM $VISIBLE_SUBSCRIPTIONS s

        INNER JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id AND fgs.group_id = :groupId

        LEFT JOIN feed_last_updated lu
        ON s.uid = lu.subscription_id

        WHERE lu.last_updated IS NULL
        AND s.uid NOT IN (SELECT subscription_id FROM feed_refresh_pauses)

        ORDER BY s.name COLLATE NOCASE ASC
        """
    )
    abstract fun getNotLoadedSubscriptionsForGroup(groupId: Long): List<SubscriptionEntity>

    @Query(
        """
        SELECT s.* FROM $VISIBLE_SUBSCRIPTIONS s

        LEFT JOIN feed_last_updated lu
        ON s.uid = lu.subscription_id 

        WHERE (lu.last_updated IS NULL OR lu.last_updated < :outdatedThreshold)
        AND s.uid NOT IN (SELECT subscription_id FROM feed_refresh_pauses)
        """
    )
    abstract fun getAllOutdated(outdatedThreshold: OffsetDateTime): Flowable<List<SubscriptionEntity>>

    @Query(
        """
        SELECT s.* FROM $VISIBLE_SUBSCRIPTIONS s

        INNER JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id AND fgs.group_id = :groupId

        LEFT JOIN feed_last_updated lu
        ON s.uid = lu.subscription_id

        WHERE (lu.last_updated IS NULL OR lu.last_updated < :outdatedThreshold)
        AND s.uid NOT IN (SELECT subscription_id FROM feed_refresh_pauses)
        """
    )
    abstract fun getAllOutdatedForGroup(groupId: Long, outdatedThreshold: OffsetDateTime): Flowable<List<SubscriptionEntity>>

    @Query(
        """
        SELECT s.* FROM $VISIBLE_SUBSCRIPTIONS s

        LEFT JOIN feed_last_updated lu
        ON s.uid = lu.subscription_id

        WHERE 
            (lu.last_updated IS NULL OR lu.last_updated < :outdatedThreshold)
            AND s.notification_mode = :notificationMode
            AND s.uid NOT IN (SELECT subscription_id FROM feed_refresh_pauses)
        """
    )
    abstract fun getOutdatedWithNotificationMode(
        outdatedThreshold: OffsetDateTime,
        @NotificationMode notificationMode: Int
    ): Flowable<List<SubscriptionEntity>>
}
