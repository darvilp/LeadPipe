package org.schabi.newpipe.database.subscription

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.Transaction
import androidx.room.Upsert
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Maybe
import org.schabi.newpipe.database.BasicDAO

@Dao
abstract class SubscriptionDAO : BasicDAO<SubscriptionEntity> {
    @Query(
        """
        SELECT s.*, s.notification_mode = 1 AS alertsEnabled, p.subscription_id IS NULL AS refreshEnabled
        FROM $VISIBLE_SUBSCRIPTIONS s LEFT JOIN feed_refresh_pauses p ON s.uid = p.subscription_id
        WHERE (:groupId = -1 OR s.uid IN (
            SELECT subscription_id FROM feed_group_subscription_join WHERE group_id = :groupId
        )) AND (:filter = '' OR s.name LIKE '%' || :filter || '%')
        ORDER BY s.name COLLATE NOCASE ASC
        """
    )
    abstract fun observeSettings(groupId: Long, filter: String): Flowable<List<ChannelSettings>>

    @Query("SELECT s.*, s.notification_mode = 1 AS alertsEnabled, p.subscription_id IS NULL AS refreshEnabled FROM $VISIBLE_SUBSCRIPTIONS s " +
        "LEFT JOIN feed_refresh_pauses p ON s.uid = p.subscription_id WHERE s.uid IN (:ids)")
    abstract fun settingsForIds(ids: List<Long>): List<ChannelSettings>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun pause(pauses: List<FeedRefreshPause>)

    @Query("DELETE FROM feed_refresh_pauses WHERE subscription_id IN (:ids)")
    abstract fun resume(ids: List<Long>)

    @Query("UPDATE subscriptions SET notification_mode = :mode WHERE uid IN (:ids)")
    abstract fun setNotificationMode(ids: List<Long>, @NotificationMode mode: Int)

    @Query("UPDATE subscriptions SET name = :name, avatar_url = :avatar, " +
        "description = :description, subscriber_count = :subscribers WHERE uid = :id")
    abstract fun updateMetadata(id: Long, name: String?, avatar: String?, description: String?, subscribers: Long?)

    fun updateMetadata(channel: SubscriptionEntity) = updateMetadata(
        channel.uid, channel.name, channel.avatarUrl, channel.description, channel.subscriberCount
    )

    @Query("SELECT COUNT(*) FROM $VISIBLE_SUBSCRIPTIONS")
    abstract fun rowCount(): Flowable<Long>

    @Query("SELECT * FROM $VISIBLE_SUBSCRIPTIONS WHERE service_id = :serviceId")
    abstract override fun listByService(serviceId: Int): Flowable<List<SubscriptionEntity>>

    @Query("SELECT * FROM $VISIBLE_SUBSCRIPTIONS ORDER BY name COLLATE NOCASE ASC")
    abstract override fun getAll(): Flowable<List<SubscriptionEntity>>

    @Query(
        """
        SELECT * FROM $VISIBLE_SUBSCRIPTIONS

        WHERE name LIKE '%' || :filter || '%'

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsFiltered(filter: String): Flowable<List<SubscriptionEntity>>

    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT * FROM $VISIBLE_SUBSCRIPTIONS s

        LEFT JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id

        WHERE (fgs.group_id = :currentGroupId)

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsForCurrentGroup(
        currentGroupId: Long
    ): Flowable<List<SubscriptionEntity>>

    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT * FROM $VISIBLE_SUBSCRIPTIONS s

        LEFT JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id

        WHERE (fgs.group_id = :currentGroupId)
        AND s.name LIKE '%' || :filter || '%'

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsForCurrentGroupFiltered(
        currentGroupId: Long,
        filter: String
    ): Flowable<List<SubscriptionEntity>>


    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT * FROM $VISIBLE_SUBSCRIPTIONS s

        LEFT JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id

        WHERE (fgs.subscription_id IS NULL OR fgs.group_id = :currentGroupId)

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsOnlyUngrouped(
        currentGroupId: Long
    ): Flowable<List<SubscriptionEntity>>

    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT * FROM $VISIBLE_SUBSCRIPTIONS s

        LEFT JOIN feed_group_subscription_join fgs
        ON s.uid = fgs.subscription_id

        WHERE (fgs.subscription_id IS NULL OR fgs.group_id = :currentGroupId)
        AND s.name LIKE '%' || :filter || '%'

        ORDER BY name COLLATE NOCASE ASC
        """
    )
    abstract fun getSubscriptionsOnlyUngroupedFiltered(
        currentGroupId: Long,
        filter: String
    ): Flowable<List<SubscriptionEntity>>

    @Query("SELECT * FROM $VISIBLE_SUBSCRIPTIONS WHERE url = :url AND service_id = :serviceId")
    abstract fun getSubscriptionFlowable(serviceId: Int, url: String): Flowable<List<SubscriptionEntity>>

    @Query("SELECT * FROM $VISIBLE_SUBSCRIPTIONS WHERE url = :url AND service_id = :serviceId")
    abstract fun getSubscription(serviceId: Int, url: String): Maybe<SubscriptionEntity>

    @Query("SELECT * FROM $VISIBLE_SUBSCRIPTIONS WHERE uid = :subscriptionId")
    abstract fun getSubscription(subscriptionId: Long): SubscriptionEntity?

    @Query("DELETE FROM subscriptions")
    abstract override fun deleteAll(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    internal abstract fun silentInsertAllInternal(entities: List<SubscriptionEntity>): List<Long>

    @Transaction
    open fun insertAllIgnoringExisting(
        entities: List<SubscriptionEntity>
    ): List<SubscriptionEntity> {
        val insertUidList = silentInsertAllInternal(entities)

        return entities.mapIndexedNotNull { index, entity ->
            insertUidList[index].takeIf { it != -1L }?.let { uid ->
                entity.apply { this.uid = uid }
            }
        }
    }

    @Query("SELECT uid FROM subscriptions WHERE service_id = :serviceId AND url = :url")
    abstract fun exactId(serviceId: Int, url: String): Long?

    @Query(
        """
        SELECT s.*, EXISTS (SELECT 1 FROM subscription_memberships m
            WHERE m.subscription_id = s.uid AND m.origin = 'local') AS locally_owned
        FROM $VISIBLE_SUBSCRIPTIONS s WHERE s.service_id = :serviceId AND s.url = :url
        """
    )
    abstract fun observeOwnership(serviceId: Int, url: String): Flowable<List<SubscriptionOwnership>>

    @Query(
        "SELECT s.* FROM subscriptions s JOIN subscription_memberships m " +
            "ON m.subscription_id = s.uid WHERE m.origin = 'local' ORDER BY s.uid"
    )
    abstract fun localSubscriptions(): List<SubscriptionEntity>

    @Query("SELECT subscription_id FROM subscription_memberships WHERE origin = 'local' ORDER BY subscription_id")
    abstract fun observeLocalIds(): Flowable<List<Long>>

    @Query("SELECT * FROM subscriptions WHERE service_id IN (:serviceIds) ORDER BY uid")
    abstract fun syncCandidates(serviceIds: List<Int>): List<SubscriptionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun addMembership(membership: SubscriptionMembership): Long

    @Query("SELECT subscription_id FROM subscription_memberships WHERE origin = :origin")
    abstract fun memberIds(origin: String): List<Long>

    @Query("DELETE FROM subscription_memberships WHERE subscription_id = :id AND origin = :origin")
    abstract fun removeMembership(id: Long, origin: String): Int

    @Query(
        "DELETE FROM subscriptions WHERE uid = :id AND NOT EXISTS " +
            "(SELECT 1 FROM subscription_memberships WHERE subscription_id = :id)"
    )
    abstract fun deleteIfUnowned(id: Long): Int

    @Query("SELECT * FROM $VISIBLE_SUBSCRIPTIONS")
    abstract fun visibleNow(): List<SubscriptionEntity>

    @Query("SELECT origin FROM subscription_mirror LIMIT 1")
    abstract fun mirror(): String?

    @Query("SELECT :serviceId IN (0, 5, 6) AND EXISTS(SELECT 1 FROM subscription_mirror)")
    abstract fun observeMirror(serviceId: Int): Flowable<Boolean>

    @Insert
    abstract fun followStrictly(mirror: SubscriptionMirror)

    @Query("DELETE FROM subscription_mirror")
    abstract fun stopMirroring()

    @Query("SELECT * FROM subscription_hidden ORDER BY name COLLATE NOCASE")
    abstract fun hidden(): List<HiddenSubscription>

    @Upsert
    abstract fun hide(channel: HiddenSubscription)

    @Query("DELETE FROM subscription_hidden WHERE service_id = :serviceId AND url = :url")
    abstract fun show(serviceId: Int, url: String)

    @Query("DELETE FROM subscription_hidden")
    abstract fun clearHidden()

    @Query("SELECT * FROM subscription_versions WHERE origin = :origin")
    abstract fun versions(origin: String): List<SubscriptionVersion>

    @Upsert
    abstract fun saveVersions(versions: List<SubscriptionVersion>)

    @Query("DELETE FROM subscription_versions WHERE origin = :origin")
    abstract fun forgetVersions(origin: String)

    @Query("DELETE FROM subscription_versions")
    abstract fun clearVersions()

    @Transaction
    open fun clearSyncRules() {
        stopMirroring()
        clearHidden()
        clearVersions()
    }

    @Transaction
    open fun removeOnDevice(id: Long): Boolean {
        val channel = getSubscription(id) ?: return false
        if (channel.serviceId in listOf(0, 5, 6) && mirror() != null) return false
        if (!unsubscribeLocally(id)) {
            hide(HiddenSubscription(channel.serviceId, channel.url, channel.name.orEmpty()))
        }
        return true
    }

    /** Returns true only when this is a new local follow, including an adopted peer channel. */
    @Transaction
    open fun subscribeLocally(entity: SubscriptionEntity): Boolean {
        if (entity.serviceId in listOf(0, 5, 6) && mirror() != null) return false
        show(entity.serviceId, entity.url)
        val id = exactId(entity.serviceId, entity.url) ?: insert(entity)
        entity.uid = id
        return addMembership(SubscriptionMembership(id, SubscriptionMembership.LOCAL)) != -1L
    }

    /** A channel is still visible when another device owns it. */
    @Transaction
    open fun unsubscribeLocally(id: Long): Boolean {
        if (removeMembership(id, SubscriptionMembership.LOCAL) == 0) return false
        return deleteIfUnowned(id) > 0
    }

    @Query(
        "SELECT COUNT(*) FROM subscriptions WHERE EXISTS " +
            "(SELECT 1 FROM subscription_memberships WHERE subscription_id = uid AND origin != 'local') " +
            "AND NOT EXISTS (SELECT 1 FROM subscription_memberships WHERE subscription_id = uid AND origin = 'local')"
    )
    abstract fun peerOnlyCount(): Int

    @Query(
        "DELETE FROM subscriptions WHERE EXISTS " +
            "(SELECT 1 FROM subscription_memberships WHERE subscription_id = uid AND origin != 'local') " +
            "AND NOT EXISTS (SELECT 1 FROM subscription_memberships WHERE subscription_id = uid AND origin = 'local')"
    )
    abstract fun deletePeerOnly(): Int

    @Query("DELETE FROM subscription_memberships WHERE origin != 'local'")
    abstract fun deletePeerMemberships()

    @Query("SELECT revision FROM subscription_sync_revisions WHERE origin = :origin")
    abstract fun acceptedRevision(origin: String): Long?

    @Upsert
    abstract fun setAcceptedRevision(revision: SubscriptionSyncRevision)

    @Query("UPDATE subscription_sync_revisions SET revision = -revision WHERE revision > 0")
    abstract fun allowAcceptedRevisionReplay()

    @Transaction
    open fun upsertAll(entities: List<SubscriptionEntity>): List<SubscriptionEntity> {
        val insertUidList = silentInsertAllInternal(entities)

        insertUidList.forEachIndexed { index: Int, uidFromInsert: Long ->
            val entity = entities[index]

            if (uidFromInsert != -1L) {
                entity.uid = uidFromInsert
            } else {
                val subscriptionIdFromDb = exactId(entity.serviceId, entity.url)
                    ?: throw IllegalStateException("Subscription cannot be null just after insertion.")
                entity.uid = subscriptionIdFromDb

                updateMetadata(entity)
            }
        }

        return entities
    }
}
