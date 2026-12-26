package org.schabi.newpipe.database.feed.dao

import org.schabi.newpipe.database.subscription.VISIBLE_SUBSCRIPTIONS
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Maybe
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

@Dao
abstract class FeedDAO {
    @Query("DELETE FROM feed")
    abstract fun deleteAll(): Int

    @Query(
        """
        SELECT s.*, sst.progress_time, $FEED_DATE
        FROM streams s

        LEFT JOIN stream_state sst
        ON s.uid = sst.stream_id

        LEFT JOIN stream_history sh
        ON s.uid = sh.stream_id

        INNER JOIN feed f
        ON s.uid = f.stream_id AND f.subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS)

        ORDER BY feed_date DESC, s.uploader ASC, s.uid DESC
        LIMIT 500
        """
    )
    abstract fun getAllStreams(): Maybe<List<StreamWithState>>

    @Query(
        """
        SELECT s.*, sst.progress_time, $FEED_DATE
        FROM streams s

        LEFT JOIN stream_state sst
        ON s.uid = sst.stream_id

        LEFT JOIN stream_history sh
        ON s.uid = sh.stream_id

        INNER JOIN feed f
        ON s.uid = f.stream_id AND f.subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS)

        INNER JOIN feed_group_subscription_join fgs
        ON fgs.subscription_id = f.subscription_id

        INNER JOIN feed_group fg
        ON fg.uid = fgs.group_id

        WHERE fgs.group_id = :groupId
        AND (f.content_selection & COALESCE(
            fgs.content_selection_override,
            fg.content_selection
        )) != 0

        ORDER BY feed_date DESC, s.uploader ASC, s.uid DESC
        LIMIT 500
        """
    )
    abstract fun getAllStreamsForGroup(groupId: Long): Maybe<List<StreamWithState>>

    /**
     * @see StreamStateEntity.isFinished()
     * @see StreamStateEntity.PLAYBACK_FINISHED_END_MILLISECONDS
     * @return all of the non-live, never-played and non-finished streams in the feed
     *         (all of the cited conditions must hold for a stream to be in the returned list)
     */
    @Query(
        """
        SELECT s.*, sst.progress_time, $FEED_DATE
        FROM streams s

        LEFT JOIN stream_state sst
        ON s.uid = sst.stream_id

        LEFT JOIN stream_history sh
        ON s.uid = sh.stream_id    
            
        INNER JOIN feed f
        ON s.uid = f.stream_id AND f.subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS)

        WHERE (
            sh.stream_id IS NULL
            OR sst.stream_id IS NULL
            OR sst.progress_time < s.duration * 1000 - ${StreamStateEntity.PLAYBACK_FINISHED_END_MILLISECONDS}
            OR sst.progress_time < s.duration * 1000 * 3 / 4
            OR s.stream_type = 'LIVE_STREAM'
            OR s.stream_type = 'AUDIO_LIVE_STREAM'
        )

        ORDER BY feed_date DESC, s.uploader ASC, s.uid DESC
        LIMIT 500
        """
    )
    abstract fun getLiveOrNotPlayedStreams(): Maybe<List<StreamWithState>>

    /**
     * @see StreamStateEntity.isFinished()
     * @see StreamStateEntity.PLAYBACK_FINISHED_END_MILLISECONDS
     * @param groupId the group id to get streams of
     * @return all of the non-live, never-played and non-finished streams for the given feed group
     *         (all of the cited conditions must hold for a stream to be in the returned list)
     */
    @Query(
        """
        SELECT s.*, sst.progress_time, $FEED_DATE
        FROM streams s

        LEFT JOIN stream_state sst
        ON s.uid = sst.stream_id
        
        LEFT JOIN stream_history sh
        ON s.uid = sh.stream_id
        
        INNER JOIN feed f
        ON s.uid = f.stream_id AND f.subscription_id IN (SELECT uid FROM $VISIBLE_SUBSCRIPTIONS)

        INNER JOIN feed_group_subscription_join fgs
        ON fgs.subscription_id = f.subscription_id

        INNER JOIN feed_group fg
        ON fg.uid = fgs.group_id

        WHERE fgs.group_id = :groupId
        AND (f.content_selection & COALESCE(
            fgs.content_selection_override,
            fg.content_selection
        )) != 0
        AND (
            sh.stream_id IS NULL
            OR sst.stream_id IS NULL
            OR sst.progress_time < s.duration * 1000 - ${StreamStateEntity.PLAYBACK_FINISHED_END_MILLISECONDS}
            OR sst.progress_time < s.duration * 1000 * 3 / 4
            OR s.stream_type = 'LIVE_STREAM'
            OR s.stream_type = 'AUDIO_LIVE_STREAM'
        )

        ORDER BY feed_date DESC, s.uploader ASC, s.uid DESC
        LIMIT 500
        """
    )
    abstract fun getLiveOrNotPlayedStreamsForGroup(groupId: Long): Maybe<List<StreamWithState>>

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

    @Query(
        """
        DELETE FROM feed
        
        WHERE feed.subscription_id = :subscriptionId

        AND EXISTS (
            SELECT 1 FROM streams s
            WHERE s.uid = feed.stream_id
        )
        """
    )
    abstract fun unlinkOldLivestreams(subscriptionId: Long)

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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    internal abstract fun insertLastUpdated(lastUpdatedEntity: FeedLastUpdatedEntity): Long

    @Update(onConflict = OnConflictStrategy.IGNORE)
    internal abstract fun updateLastUpdated(lastUpdatedEntity: FeedLastUpdatedEntity)

    @Transaction
    open fun setLastUpdatedForSubscription(lastUpdatedEntity: FeedLastUpdatedEntity) {
        val id = insertLastUpdated(lastUpdatedEntity)

        if (id == -1L) {
            updateLastUpdated(lastUpdatedEntity)
        }
    }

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
