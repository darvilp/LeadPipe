package org.schabi.newpipe.local.subscription

import android.content.Context
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import org.schabi.newpipe.R
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.subscription.ChannelSettingsStore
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

enum class Removal(val message: Int) {
    UNSUBSCRIBED(R.string.channel_unsubscribed),
    HIDDEN(R.string.subscriptions_hidden_here),
    LOCKED(R.string.subscriptions_locked)
}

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
        subscriptionTable.updateMetadata(subscriptionEntity)
        feedDatabaseManager.upsertAll(subscriptionId, info.relatedItems)
    }

    fun updateChannelInfo(info: ChannelInfo): Completable = subscriptionTable.getSubscription(info.serviceId, info.url)
        .flatMapCompletable {
            Completable.fromRunnable {
                if (info.name == null) return@fromRunnable
                it.setData(info.name, info.avatarUrl, info.description, info.subscriberCount)
                subscriptionTable.updateMetadata(it)
                feedDatabaseManager.upsertAll(it.uid, info.relatedItems)
            }
        }

    fun updateNotificationMode(serviceId: Int, url: String, @NotificationMode mode: Int): Completable {
        return subscriptionTable.getSubscription(serviceId, url).flatMapCompletable { subscription ->
            Completable.fromAction {
                ChannelSettingsStore(database).save(
                    emptyMap(), mapOf(subscription.uid to (mode == NotificationMode.ENABLED))
                )
            }
        }
    }

    /** Return the current subscription, or null if removed while the feed was updating. */
    fun updateFromInfo(info: FeedUpdateInfo): SubscriptionEntity? {
        val subscriptionEntity = subscriptionTable.getSubscription(info.uid) ?: return null
        if (subscriptionEntity.name == info.name &&
            (info.avatarUrl == null || info.avatarUrl == subscriptionEntity.avatarUrl) &&
            (info.description == null || info.description == subscriptionEntity.description) &&
            (info.subscriberCount == null || info.subscriberCount == subscriptionEntity.subscriberCount)
        ) return subscriptionEntity

        subscriptionEntity.name = info.name

        // some services do not provide an avatar URL
        info.avatarUrl?.let { subscriptionEntity.avatarUrl = it }

        // these two fields are null if the feed info was fetched using the fast feed method
        info.description?.let { subscriptionEntity.description = it }
        info.subscriberCount?.let { subscriptionEntity.subscriberCount = it }

        subscriptionTable.updateMetadata(subscriptionEntity)
        return subscriptionEntity
    }

    fun deleteSubscription(serviceId: Int, url: String): Single<Removal> {
        return Single.fromCallable {
            database.runInTransaction(Callable {
                val id = subscriptionTable.exactId(serviceId, url)
                when {
                    id == null -> Removal.UNSUBSCRIBED
                    !subscriptionTable.removeOnDevice(id) -> Removal.LOCKED
                    subscriptionTable.exactId(serviceId, url) == null -> Removal.UNSUBSCRIBED
                    else -> Removal.HIDDEN
                }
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

    fun insertSubscription(subscriptionEntity: SubscriptionEntity, info: ChannelInfo): Boolean {
        return database.runInTransaction(Callable {
            val subscribed = subscriptionTable.subscribeLocally(subscriptionEntity)
            if (subscribed) feedDatabaseManager.upsertAll(subscriptionEntity.uid, info.relatedItems)
            subscribed
        })
    }

    fun deleteSubscription(subscriptionEntity: SubscriptionEntity) {
        subscriptionTable.removeOnDevice(subscriptionEntity.uid)
    }
}
