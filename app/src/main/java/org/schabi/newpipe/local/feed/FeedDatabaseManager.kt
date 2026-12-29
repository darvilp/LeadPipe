package org.schabi.newpipe.local.feed

import android.content.Context
import android.util.Log
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Maybe
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.MainActivity.DEBUG
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.feed.model.FeedContentSelection
import org.schabi.newpipe.database.feed.model.FeedEntity
import org.schabi.newpipe.database.feed.model.FeedGroupContentRules
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.feed.model.FeedGroupSubscriptionEntity
import org.schabi.newpipe.database.feed.model.FeedLastUpdatedEntity
import org.schabi.newpipe.database.stream.StreamWithState
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.subscription.NotificationMode
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.local.feed.service.FeedContentClassifier
import org.schabi.newpipe.local.feed.service.FeedStreamItem
import org.schabi.newpipe.local.subscription.FeedGroupIcon
import org.schabi.newpipe.util.StreamTypeUtil.isLiveStream
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

class FeedDatabaseManager internal constructor(private val database: AppDatabase) {
    constructor(context: Context) : this(NewPipeDatabase.getInstance(context))

    private val feedTable = database.feedDAO()
    private val feedGroupTable = database.feedGroupDAO()
    private val streamTable = database.streamDAO()

    companion object {
        /**
         * Only items that are newer than this will be saved.
         */
        val FEED_OLDEST_ALLOWED_DATE: OffsetDateTime
            get() = LocalDate.now().minusWeeks(13).atStartOfDay().atOffset(ZoneOffset.UTC)
    }

    fun groups() = feedGroupTable.getAll()

    fun database() = database

    fun getStreams(
        groupId: Long = FeedGroupEntity.GROUP_ALL_ID,
        getPlayedStreams: Boolean = true,
        display: FeedDisplay = FeedDisplay(),
        channel: Long? = null,
        limit: Int = 500
    ): Maybe<List<StreamWithState>> = Maybe.fromCallable {
        feedTable.snapshot(groupId, getPlayedStreams, display.order, display.perChannel, channel, limit)
    }

    fun outdatedSubscriptions(outdatedThreshold: OffsetDateTime) = feedTable.getAllOutdated(outdatedThreshold)

    fun outdatedSubscriptionsWithNotificationMode(
        outdatedThreshold: OffsetDateTime,
        @NotificationMode notificationMode: Int
    ) = feedTable.getOutdatedWithNotificationMode(outdatedThreshold, notificationMode)

    fun notLoadedCount(groupId: Long = FeedGroupEntity.GROUP_ALL_ID): Flowable<Long> {
        return when (groupId) {
            FeedGroupEntity.GROUP_ALL_ID -> feedTable.notLoadedCount()
            else -> feedTable.notLoadedCountForGroup(groupId)
        }
    }

    fun outdatedSubscriptionsForGroup(
        groupId: Long = FeedGroupEntity.GROUP_ALL_ID,
        outdatedThreshold: OffsetDateTime
    ) = feedTable.getAllOutdatedForGroup(groupId, outdatedThreshold)

    fun markAsOutdated(subscriptionId: Long) = feedTable
        .setLastUpdatedForSubscription(FeedLastUpdatedEntity(subscriptionId, null))

    /** Called inside the feed write transaction, before the incoming streams are stored. */
    fun newStreamsForNotification(
        subscriptionId: Long,
        items: List<StreamInfoItem>,
        complete: Boolean,
        cutoff: OffsetDateTime = FEED_OLDEST_ALLOWED_DATE
    ): List<StreamInfoItem> {
        val eligible = items.filter { it.uploadDate?.offsetDateTime()?.isAfter(cutoff) == true }
            .distinctBy { it.url }
        val fresh = database.streamNotificationHistoryDao().record(
            subscriptionId, eligible.map { it.url }, complete, System.currentTimeMillis()
        )
        // Preserve suppression for streams already in history, a playlist or another feed.
        val candidates = eligible.filter { it.url in fresh }
        val known = candidates.groupBy { it.serviceId }.mapValues { (service, group) ->
            group.map { it.url }.chunked(500).flatMap { streamTable.existingUrls(service, it) }.toSet()
        }
        return candidates.filterNot { it.url in known.getValue(it.serviceId) }
    }

    fun upsertAll(
        subscriptionId: Long,
        items: List<StreamInfoItem>,
        oldestAllowedDate: OffsetDateTime = FEED_OLDEST_ALLOWED_DATE
    ) {
        upsertAllWithContent(
            subscriptionId,
            items.map { FeedStreamItem(it, FeedContentClassifier.fromStream(it)) },
            oldestAllowedDate
        )
    }

    fun upsertAllWithContent(
        subscriptionId: Long,
        items: List<FeedStreamItem>,
        oldestAllowedDate: OffsetDateTime = FEED_OLDEST_ALLOWED_DATE,
        complete: Boolean = true
    ) {
        val itemsToInsert = FeedContentClassifier.mergeDuplicates(items).filter { (stream) ->
            isLiveStream(stream.streamType) ||
                stream.uploadDate?.offsetDateTime()?.isBefore(oldestAllowedDate) == false
        }
        val streams = itemsToInsert.map { (item) ->
            if (item.uploaderName.isNullOrEmpty()) item.uploaderName = "Unknown"
            StreamEntity(item)
        }
        database.runInTransaction {
            // Refresh replaces this subscription's links. Snapshot active broadcasts before
            // updating stream types, so an archive never inherits a live sort key.
            val previous = if (!complete || streams.any { isLiveStream(it.streamType) }) {
                feedTable.liveLinks(subscriptionId).associateBy { it.link.streamId }
            } else {
                emptyMap()
            }
            val now = OffsetDateTime.now(ZoneOffset.UTC)
            val ids = streamTable.upsertAll(streams)
            val links = ids.mapIndexed { index, id ->
                val link = FeedEntity(id, subscriptionId, itemsToInsert[index].contentSelection)
                val stream = streams[index]
                if (!isLiveStream(stream.streamType)) return@mapIndexed link

                val start = itemsToInsert[index].stream.startAt
                    .takeIf { it in 1L..now.toInstant().toEpochMilli() }
                    ?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC) }
                val datedLive = stream.uploadDate?.takeIf {
                    stream.isUploadDateApproximation == false &&
                        it.toInstant().toEpochMilli() > 0 && !it.isAfter(now)
                }
                // A service can reuse a channel URL for a later broadcast.
                val cached = previous[id]?.link?.takeUnless {
                    start != null && it.liveFirstSeen?.isBefore(start) == true
                }
                link.copy(
                    liveFirstSeen = cached?.liveFirstSeen ?: now,
                    liveStartedAt = start ?: cached?.liveStartedAt ?: datedLive
                )
            }
            val retained = if (!complete && previous.isNotEmpty()) {
                // An archive can be too old or undated to insert. Only preserve broadcasts
                // that were absent from the original partial page.
                val seen = items.mapTo(hashSetOf()) { it.stream.serviceId to it.stream.url }
                previous.values.filter { (it.serviceId to it.url) !in seen }.map { it.link }
            } else emptyList()
            feedTable.replaceSubscriptionStreams(subscriptionId, links + retained)
            feedTable.setLastUpdatedForSubscription(FeedLastUpdatedEntity(subscriptionId, now))
        }
    }

    fun removeOrphansOrOlderStreams(oldestAllowedDate: OffsetDateTime = FEED_OLDEST_ALLOWED_DATE) {
        database.streamNotificationHistoryDao().prune(oldestAllowedDate.toInstant().toEpochMilli())
        feedTable.unlinkStreamsOlderThan(oldestAllowedDate)
        streamTable.deleteOrphans()
    }

    fun clear() {
        feedTable.deleteAll()
        val deletedOrphans = streamTable.deleteOrphans()
        if (DEBUG) {
            Log.d(
                this::class.java.simpleName,
                "clear() → streamTable.deleteOrphans() → $deletedOrphans"
            )
        }
    }

    // /////////////////////////////////////////////////////////////////////////
    // Feed Groups
    // /////////////////////////////////////////////////////////////////////////

    fun subscriptionIdsForGroup(groupId: Long): Flowable<List<Long>> {
        return feedGroupTable.getSubscriptionIdsFor(groupId)
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun subscriptionsForGroup(groupId: Long): Flowable<List<FeedGroupSubscriptionEntity>> {
        return feedGroupTable.getSubscriptionsForGroup(groupId)
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun updateSubscriptionsForGroup(groupId: Long, subscriptionIds: List<Long>): Completable {
        return Completable
            .fromCallable { feedGroupTable.updateSubscriptionsForGroup(groupId, subscriptionIds) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun createGroup(name: String, icon: FeedGroupIcon): Maybe<Long> {
        return Maybe.fromCallable { feedGroupTable.insert(FeedGroupEntity(0, name, icon)) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun createGroupWithContentRules(
        name: String,
        icon: FeedGroupIcon,
        contentSelection: FeedContentSelection,
        subscriptionIds: Set<Long>,
        contentSelectionOverrides: Map<Long, FeedContentSelection>
    ): Completable {
        val submittedSubscriptions = subscriptionIds.toSet()
        val submittedOverrides = FeedGroupContentRules.normalizeOverrides(
            contentSelection, submittedSubscriptions, contentSelectionOverrides
        )
        return Completable.fromAction {
            database.runInTransaction {
                val groupId = feedGroupTable.insert(
                    FeedGroupEntity(0, name, icon, contentSelection = contentSelection)
                )
                feedGroupTable.updateContentRulesForGroup(
                    groupId,
                    submittedSubscriptions,
                    submittedOverrides
                )
            }
        }.subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
    }

    fun getGroup(groupId: Long): Maybe<FeedGroupEntity> {
        return feedGroupTable.getGroup(groupId)
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun updateGroup(feedGroupEntity: FeedGroupEntity): Completable {
        return Completable.fromCallable { feedGroupTable.update(feedGroupEntity) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun updateGroupWithContentRules(
        feedGroupEntity: FeedGroupEntity,
        subscriptionIds: Set<Long>,
        contentSelectionOverrides: Map<Long, FeedContentSelection>
    ): Completable {
        val submittedSubscriptions = subscriptionIds.toSet()
        val submittedOverrides = FeedGroupContentRules.normalizeOverrides(
            feedGroupEntity.contentSelection, submittedSubscriptions, contentSelectionOverrides
        )
        return Completable.fromAction {
            database.runInTransaction {
                feedGroupTable.updateContentRulesForGroup(
                    feedGroupEntity.uid,
                    submittedSubscriptions,
                    submittedOverrides
                )
                feedGroupTable.update(feedGroupEntity)
            }
        }.subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
    }

    fun deleteGroup(groupId: Long): Completable {
        return Completable.fromCallable { feedGroupTable.delete(groupId) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun updateGroupsOrder(groupIdList: List<Long>): Completable {
        var index = 0L
        val orderMap = groupIdList.associateBy({ it }, { index++ })

        return Completable.fromCallable { feedGroupTable.updateOrder(orderMap) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun oldestSubscriptionUpdate(groupId: Long): Flowable<List<OffsetDateTime>> {
        return when (groupId) {
            FeedGroupEntity.GROUP_ALL_ID -> feedTable.oldestSubscriptionUpdateFromAll()
            else -> feedTable.oldestSubscriptionUpdate(groupId)
        }
    }
}
