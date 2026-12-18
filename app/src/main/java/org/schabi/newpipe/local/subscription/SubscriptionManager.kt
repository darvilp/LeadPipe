package org.schabi.newpipe.local.subscription

import android.content.Context
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.subscription.NotificationMode
import org.schabi.newpipe.database.subscription.SubscriptionDAO
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.database.subscription.SubscriptionMembership
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.subscription.SubscriptionItem
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.feed.service.FeedUpdateInfo
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync
import java.util.concurrent.Callable

class SubscriptionManager(context: Context) {
    private val appContext = context.applicationContext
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
                    if (currentGroupId != FeedGroupEntity.GROUP_ALL_ID) {
                        subscriptionTable.getSubscriptionsForCurrentGroupFiltered(currentGroupId, filterQuery)
                    }
                    else subscriptionTable.getSubscriptionsFiltered(filterQuery)
                }
            }
            showOnlyUngrouped -> subscriptionTable.getSubscriptionsOnlyUngrouped(currentGroupId)
            currentGroupId != FeedGroupEntity.GROUP_ALL_ID -> subscriptionTable.getSubscriptionsForCurrentGroup(currentGroupId)
            else -> subscriptionTable.all
        }
    }

    fun upsertAll(infoList: List<ChannelInfo>): List<SubscriptionEntity> {
        return database.runInTransaction(Callable {
            val entities = infoList.map { SubscriptionEntity.from(it) }
            val newChannels = entities.filter {
                subscriptionTable.exactId(it.serviceId, it.url) == null
            }
            val subscriptions = subscriptionTable.upsertAll(entities)
            newChannels.forEach { markLocal(it.serviceId, it.url) }
            infoList.forEachIndexed { index, info ->
                feedDatabaseManager.upsertAll(subscriptions[index].uid, info.relatedItems)
            }
            subscriptions
        })
    }

    fun insertAll(subscriptionItems: List<SubscriptionItem>): List<SubscriptionEntity> =
        database.runInTransaction(Callable {
            val inserted = subscriptionTable.insertAllIgnoringExisting(
                subscriptionItems.map { SubscriptionEntity.from(it) }
            )
            subscriptionItems.forEach { markLocal(it.serviceId, it.url) }
            inserted
        })

    private fun markLocal(serviceId: Int, url: String) {
        subscriptionTable.exactId(serviceId, url)?.let {
            subscriptionTable.addMembership(SubscriptionMembership(it, SubscriptionMembership.LOCAL))
        }
    }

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

    fun deleteSubscription(serviceId: Int, url: String): Single<Boolean> {
        return Single.fromCallable {
            database.runInTransaction(Callable {
                subscriptionTable.exactId(serviceId, url)?.let(::removeLocal) ?: false
            })
        }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun deleteAllSubscriptions(): Completable {
        return Completable.fromAction { SubscriptionSync.clearAll(appContext) }
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
    }

    fun insertSubscription(subscriptionEntity: SubscriptionEntity, info: ChannelInfo) {
        database.runInTransaction {
            val subscriptionId = subscriptionTable.exactId(subscriptionEntity.serviceId, subscriptionEntity.url)
                ?: subscriptionTable.insert(subscriptionEntity)
            subscriptionTable.addMembership(SubscriptionMembership(subscriptionId, SubscriptionMembership.LOCAL))
            feedDatabaseManager.upsertAll(subscriptionId, info.relatedItems)
        }
    }

    fun deleteSubscription(subscriptionEntity: SubscriptionEntity) {
        database.runInTransaction { removeLocal(subscriptionEntity.uid) }
    }

    private fun removeLocal(id: Long): Boolean {
        val removed = subscriptionTable.removeMembership(id, SubscriptionMembership.LOCAL) > 0
        if (removed) subscriptionTable.deleteIfUnowned(id)
        return removed
    }
}
