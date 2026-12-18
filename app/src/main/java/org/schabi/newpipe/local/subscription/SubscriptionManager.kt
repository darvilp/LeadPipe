package org.schabi.newpipe.local.subscription

import android.content.Context
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.subscription.NotificationMode
import org.schabi.newpipe.database.subscription.SubscriptionDAO
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.subscription.SubscriptionItem
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.feed.service.FeedUpdateInfo

class SubscriptionManager(context: Context) {
    private val database = NewPipeDatabase.getInstance(context)
    private val subscriptionTable = database.subscriptionDAO()
    private val feedDatabaseManager = FeedDatabaseManager(context)

    fun subscriptionTable(): SubscriptionDAO = subscriptionTable
    fun subscriptions() = subscriptionTable.all

    fun getSubscriptions(
        currentGroupId: Long = FeedGroupEntity.GROUP_ALL_ID,
        filterQuery: String = "",
        showOnlyUngrouped: Boolean = false
    ): Flowable<List<SubscriptionEntity>> {
        return when {
            filterQuery.isNotEmpty() -> {
                return if (showOnlyUngrouped) {
                    subscriptionTable.getSubscriptionsOnlyUngroupedFiltered(
                        currentGroupId, filterQuery
                    )
                } else {
                    subscriptionTable.getSubscriptionsFiltered(filterQuery)
                }
            }
            showOnlyUngrouped -> subscriptionTable.getSubscriptionsOnlyUngrouped(currentGroupId)
            else -> subscriptionTable.all
        }
    }

    fun getSubscriptionsForGroup(
        currentGroupId: Long,
        filterQuery: String = ""
    ): Flowable<List<SubscriptionEntity>> {
        return when {
            currentGroupId == FeedGroupEntity.GROUP_ALL_ID ->
                getSubscriptions(filterQuery = filterQuery)
            filterQuery.isNotEmpty() ->
                subscriptionTable.getSubscriptionsForCurrentGroupFiltered(currentGroupId, filterQuery)
            else -> subscriptionTable.getSubscriptionsForCurrentGroup(currentGroupId)
        }
    }

    fun upsertAll(infoList: List<ChannelInfo>): List<SubscriptionEntity> {
        val listEntities = subscriptionTable.upsertAll(
            infoList.map { SubscriptionEntity.from(it) }
        )

        database.runInTransaction {
            infoList.forEachIndexed { index, info ->
                feedDatabaseManager.upsertAll(listEntities[index].uid, info.relatedItems)
            }
        }

        return listEntities
    }

    fun insertAll(subscriptionItems: List<SubscriptionItem>): List<SubscriptionEntity> =
        subscriptionTable.insertAllIgnoringExisting(
            subscriptionItems.map { SubscriptionEntity.from(it) }
        )

    fun updateChannelInfo(subscriptionId: Long, info: ChannelInfo) {
        val subscriptionEntity = subscriptionTable.getSubscription(subscriptionId) ?: return
        if (info.name == null) return

        subscriptionEntity.setData(
            info.name,
            info.avatarUrl,
            info.description,
            info.subscriberCount
        )
        subscriptionTable.update(subscriptionEntity)
        feedDatabaseManager.upsertAll(subscriptionId, info.relatedItems)
    }

    fun updateChannelInfo(info: ChannelInfo): Completable = subscriptionTable.getSubscription(info.serviceId, info.url)
        .flatMapCompletable {
            Completable.fromRunnable {
                if (info.name == null) return@fromRunnable
                it.setData(info.name, info.avatarUrl, info.description, info.subscriberCount)
                subscriptionTable.update(it)
                feedDatabaseManager.upsertAll(it.uid, info.relatedItems)
            }
        }

    fun updateNotificationMode(serviceId: Int, url: String, @NotificationMode mode: Int): Completable {
        return subscriptionTable.getSubscription(serviceId, url).flatMapCompletable { subscription ->
            Completable.fromAction {
                database.runInTransaction {
                    val current = subscriptionTable.getSubscription(subscription.uid)
                        ?: return@runInTransaction
                    if (current.notificationMode != mode) {
                        current.notificationMode = mode
                        subscriptionTable.update(current)
                        // The next full feed refresh sees the configured tabs, unlike a channel lookup.
                        database.streamNotificationHistoryDao().resetBaseline(current.uid)
                    }
                }
            }
        }
    }

    /** Return the current subscription, or null if removed while the feed was updating. */
    fun updateFromInfo(info: FeedUpdateInfo): SubscriptionEntity? {
        val subscriptionEntity = subscriptionTable.getSubscription(info.uid) ?: return null

        subscriptionEntity.name = info.name

        // some services do not provide an avatar URL
        info.avatarUrl?.let { subscriptionEntity.avatarUrl = it }

        // these two fields are null if the feed info was fetched using the fast feed method
        info.description?.let { subscriptionEntity.description = it }
        info.subscriberCount?.let { subscriptionEntity.subscriberCount = it }

        subscriptionTable.update(subscriptionEntity)
        return subscriptionEntity
    }

    fun deleteSubscription(serviceId: Int, url: String): Completable {
        return Completable.fromCallable { subscriptionTable.deleteSubscription(serviceId, url) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun deleteAllSubscriptions(): Completable {
        return Completable.fromAction { subscriptionTable.deleteAll() }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun insertSubscription(subscriptionEntity: SubscriptionEntity, info: ChannelInfo) {
        database.runInTransaction {
            val subscriptionId = subscriptionTable.insert(subscriptionEntity)
            feedDatabaseManager.upsertAll(subscriptionId, info.relatedItems)
        }
    }

    fun deleteSubscription(subscriptionEntity: SubscriptionEntity) {
        subscriptionTable.delete(subscriptionEntity)
    }
}
