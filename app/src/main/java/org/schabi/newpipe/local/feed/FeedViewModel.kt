package org.schabi.newpipe.local.feed

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.preference.PreferenceManager
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.functions.Function4
import io.reactivex.rxjava3.processors.BehaviorProcessor
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.local.feed.item.StreamItem
import org.schabi.newpipe.local.feed.service.FeedEventManager
import org.schabi.newpipe.local.feed.service.FeedEventManager.Event.ErrorResultEvent
import org.schabi.newpipe.local.feed.service.FeedEventManager.Event.IdleEvent
import org.schabi.newpipe.local.feed.service.FeedEventManager.Event.ProgressEvent
import org.schabi.newpipe.local.feed.service.FeedEventManager.Event.SuccessResultEvent
import org.schabi.newpipe.util.DEFAULT_THROTTLE_TIMEOUT
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

class FeedViewModel(
    private val applicationContext: Context,
    private val groupId: Long = FeedGroupEntity.GROUP_ALL_ID,
    initialShowPlayedItems: Boolean = true
) : ViewModel() {
    private var feedDatabaseManager: FeedDatabaseManager = FeedDatabaseManager(applicationContext)

    private data class Options(val showPlayed: Boolean, val display: FeedDisplay)

    private val options = BehaviorProcessor.createDefault(
        Options(initialShowPlayedItems, FeedDisplay.read(applicationContext, groupId))
    )
    val display: FeedDisplay get() = options.value!!.display

    fun updateDisplay(display: FeedDisplay) {
        display.save(applicationContext, groupId)
        options.onNext(options.value!!.copy(display = display))
    }

    private val mutableStateLiveData = MutableLiveData<FeedState>()
    val stateLiveData: LiveData<FeedState> = mutableStateLiveData

    private val stateCache = FeedRefreshStateCache()

    // LiveData replays the last snapshot when the feed view is recreated. A refresh
    // owns one error list, also shared by redraws when the watched filter changes.
    private var handledErrors: List<Throwable> = emptyList()

    internal fun consumeItemErrors(errors: List<Throwable>): Boolean {
        if (errors === handledErrors) return false
        handledErrors = errors
        return errors.isNotEmpty()
    }

    private var combineDisposable = Flowable
        .combineLatest(
            FeedEventManager.events(),
            options.distinctUntilChanged(),
            feedDatabaseManager.notLoadedCount(groupId),
            feedDatabaseManager.oldestSubscriptionUpdate(groupId),

            Function4 { t1: FeedEventManager.Event, t2: Options,
                t3: Long, t4: List<OffsetDateTime> ->
                return@Function4 CombineResultEventHolder(t1, t2, t3, t4.firstOrNull())
            }
        )
        .throttleLatest(DEFAULT_THROTTLE_TIMEOUT, TimeUnit.MILLISECONDS)
        .subscribeOn(Schedulers.io())
        .observeOn(Schedulers.io())
        .map { (event, options, notLoadedCount, oldestUpdate) ->
            val (showPlayedItems, display) = options
            val needsSnapshot = event is IdleEvent ||
                event is SuccessResultEvent ||
                stateCache.needsSnapshot(showPlayedItems, display)
            val loadedState = if (needsSnapshot) {
                FeedState.LoadedState(
                    feedDatabaseManager
                        .getStreams(groupId, showPlayedItems, display)
                        .blockingGet(arrayListOf())
                        .map(::StreamItem),
                    oldestUpdate,
                    notLoadedCount,
                    (event as? SuccessResultEvent)?.itemsErrors ?: emptyList()
                ).let { stateCache.remember(it, showPlayedItems, display) }
            } else {
                null
            }

            val state = when (event) {
                is IdleEvent -> loadedState!!
                is ProgressEvent -> stateCache.progress(
                    event.currentProgress,
                    event.maxProgress,
                    event.progressMessage
                )
                is SuccessResultEvent -> loadedState!!
                is ErrorResultEvent -> stateCache.error(event.error)
            }
            CombineResultDataHolder(event, state)
        }
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe { (event, state) ->
            mutableStateLiveData.value = state

            if (event is ErrorResultEvent || event is SuccessResultEvent) {
                FeedEventManager.reset()
            }
        }

    override fun onCleared() {
        super.onCleared()
        combineDisposable.dispose()
    }

    private data class CombineResultEventHolder(
        val t1: FeedEventManager.Event,
        val t2: Options,
        val t3: Long,
        val t4: OffsetDateTime?
    )

    private data class CombineResultDataHolder(
        val t1: FeedEventManager.Event,
        val t2: FeedState
    )

    fun togglePlayedItems(showPlayedItems: Boolean) {
        options.onNext(options.value!!.copy(showPlayed = showPlayedItems))
    }

    fun saveShowPlayedItemsToPreferences(showPlayedItems: Boolean) =
        PreferenceManager.getDefaultSharedPreferences(applicationContext).edit {
            this.putBoolean(applicationContext.getString(R.string.feed_show_played_items_key), showPlayedItems)
            this.apply()
        }

    fun getShowPlayedItemsFromPreferences() = getShowPlayedItemsFromPreferences(applicationContext)

    companion object {
        private fun getShowPlayedItemsFromPreferences(context: Context) =
            PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.feed_show_played_items_key), true)
    }

    class Factory(
        private val context: Context,
        private val groupId: Long = FeedGroupEntity.GROUP_ALL_ID
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FeedViewModel(
                context.applicationContext,
                groupId,
                // Read initial value from preferences
                getShowPlayedItemsFromPreferences(context.applicationContext)
            ) as T
        }
    }
}
