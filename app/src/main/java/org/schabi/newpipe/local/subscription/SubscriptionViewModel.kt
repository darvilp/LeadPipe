package org.schabi.newpipe.local.subscription

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import com.xwray.groupie.Group
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.processors.BehaviorProcessor
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.subscription.item.ChannelItem
import org.schabi.newpipe.local.subscription.item.FeedGroupCardItem
import org.schabi.newpipe.util.DEFAULT_THROTTLE_TIMEOUT
import java.util.concurrent.TimeUnit

class SubscriptionViewModel(application: Application) : AndroidViewModel(application) {
    private var feedDatabaseManager: FeedDatabaseManager = FeedDatabaseManager(application)
    private var subscriptionManager = SubscriptionManager(application)

    private val mutableStateLiveData = MutableLiveData<SubscriptionState>()
    private val mutableFeedGroupsLiveData = MutableLiveData<List<Group>>()
    val stateLiveData: LiveData<SubscriptionState> = mutableStateLiveData
    val feedGroupsLiveData: LiveData<List<Group>> = mutableFeedGroupsLiveData

    private val order = BehaviorProcessor.createDefault(SubscriptionSortOrder.current(application))
    private val searchQuery = MutableLiveData<String?>()
    val filteredSubscriptionsLiveData = MediatorLiveData<List<Group>>()

    init {
        // Setup the filtering logic
        filteredSubscriptionsLiveData.addSource(stateLiveData) { state ->
            if (state is SubscriptionState.LoadedState) {
                applyFilter(state.subscriptions, searchQuery.value)
            }
        }

        filteredSubscriptionsLiveData.addSource(searchQuery) { query ->
            val currentState = stateLiveData.value
            if (currentState is SubscriptionState.LoadedState) {
                applyFilter(currentState.subscriptions, query)
            }
        }
    }

    fun refreshSortOrder() {
        val current = SubscriptionSortOrder.current(getApplication())
        if (current != order.value) order.onNext(current)
    }

    fun updateSearchQuery(query: String?) {
        searchQuery.value = query.orEmpty()
    }

    fun getCurrentSearchQuery(): String {
        return searchQuery.value ?: ""
    }

    private fun applyFilter(subscriptions: List<ChannelItem>, query: String?) {
        val lowercaseQuery = query.orEmpty().lowercase()
        val filtered = if (lowercaseQuery.isBlank()) subscriptions else subscriptions.filter {
            it.infoItem.name.lowercase().contains(lowercaseQuery)
        }
        filteredSubscriptionsLiveData.value = filtered
    }


    private var feedGroupItemsDisposable = feedDatabaseManager.groups()
        .throttleLatest(DEFAULT_THROTTLE_TIMEOUT, TimeUnit.MILLISECONDS)
        .map { it.map(::FeedGroupCardItem) }
        .subscribeOn(Schedulers.io())
        .subscribe(
            { mutableFeedGroupsLiveData.postValue(it) },
            { mutableStateLiveData.postValue(SubscriptionState.ErrorState(it)) }
        )

    private val stateItemsDisposable = Flowable.combineLatest(
        subscriptionManager.subscriptionTable().observeSettings(FeedGroupEntity.GROUP_ALL_ID, "")
            .throttleLatest(DEFAULT_THROTTLE_TIMEOUT, TimeUnit.MILLISECONDS),
        order
    ) { rows, mode -> rows to mode }
        .observeOn(Schedulers.computation())
        .map { (rows, mode) -> mode.sort(rows.map(::ChannelItem)) }
        .subscribeOn(Schedulers.io())
        .subscribe(
            { mutableStateLiveData.postValue(SubscriptionState.LoadedState(it)) },
            { mutableStateLiveData.postValue(SubscriptionState.ErrorState(it)) }
        )

    override fun onCleared() {
        super.onCleared()
        stateItemsDisposable.dispose()
        feedGroupItemsDisposable.dispose()
    }

    sealed class SubscriptionState {
        data class LoadedState(val subscriptions: List<ChannelItem>) : SubscriptionState()
        data class ErrorState(val error: Throwable? = null) : SubscriptionState()
    }
}
