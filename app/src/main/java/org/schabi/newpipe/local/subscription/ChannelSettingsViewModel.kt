package org.schabi.newpipe.local.subscription

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.SerialDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.subscription.ChannelSettings
import org.schabi.newpipe.database.subscription.ChannelSettingsStore
import org.schabi.newpipe.util.ThemeHelper

/** A draft spans both tabs and every group. Only explicit edits are written on Save. */
internal class ChannelDraft {
    val refresh = mutableStateMapOf<Long, Boolean>()
    val alerts = mutableStateMapOf<Long, Boolean>()
    val changed get() = refresh.isNotEmpty() || alerts.isNotEmpty()

    fun refreshing(row: ChannelSettings) = refresh[row.channel.uid] ?: row.refreshEnabled

    fun checked(row: ChannelSettings, notifications: Boolean) =
        if (notifications) alerts[row.channel.uid] ?: row.alertsEnabled else refreshing(row)

    fun set(rows: List<ChannelSettings>, notifications: Boolean, enabled: Boolean) {
        val edits = if (notifications) alerts else refresh
        for (row in rows) {
            if (notifications && !refreshing(row)) continue
            val original = if (notifications) row.alertsEnabled else row.refreshEnabled
            if (enabled == original) edits.remove(row.channel.uid) else edits[row.channel.uid] = enabled
        }
    }
}

internal class ChannelSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val db = NewPipeDatabase.getInstance(application)
    private val subscriptions = CompositeDisposable()
    private val selection = SerialDisposable()
    val draft = ChannelDraft()
    var grid by mutableStateOf(ThemeHelper.shouldUseGridLayout(application))
    var notifications by mutableStateOf(false)
    var search by mutableStateOf("")
    var groupId by mutableStateOf(FeedGroupEntity.GROUP_ALL_ID)
        private set
    var groups by mutableStateOf(emptyList<FeedGroupEntity>())
        private set
    var channels by mutableStateOf<List<ChannelSettings>?>(null)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    var saveFailed by mutableStateOf(false)
        private set
    var saved by mutableStateOf(false)
        private set

    fun start(initialGroup: Long, showNotifications: Boolean, initialSearch: String) {
        if (selection.get() != null) return
        search = initialSearch
        notifications = showNotifications
        groupId = initialGroup
        reload()
    }

    fun reload() {
        if (saving) return
        subscriptions.clear()
        subscriptions.add(db.feedGroupDAO().getAll()
            .subscribeOn(Schedulers.io()).observeOn(AndroidSchedulers.mainThread())
            .subscribe({ rows ->
                groups = rows
                if (groupId != FeedGroupEntity.GROUP_ALL_ID && rows.none { it.uid == groupId }) {
                    // A group removed elsewhere must not turn a pending bulk edit into an All edit.
                    selectGroup(FeedGroupEntity.GROUP_ALL_ID)
                }
            }, { loadFailed = true }))
        selectGroup(groupId)
    }

    fun selectGroup(id: Long) {
        groupId = id
        channels = null
        loadFailed = false
        val order = SubscriptionSortOrder.current(getApplication())
        selection.set(db.subscriptionDAO().observeSettings(id, "")
            .subscribeOn(Schedulers.io())
            .map { rows ->
                when (order) {
                    SubscriptionSortOrder.NAME -> rows
                    SubscriptionSortOrder.SUBSCRIBERS -> rows.sortedByDescending { it.channel.subscriberCount ?: -1L }
                    SubscriptionSortOrder.RECENTLY_ADDED -> rows.sortedByDescending { it.channel.uid }
                }
            }
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ channels = it }, { loadFailed = true }))
    }

    fun save() {
        if (saving || saved) return
        val refresh = draft.refresh.toMap()
        val alerts = draft.alerts.toMap()
        saving = true
        saveFailed = false
        subscriptions.add(
            Completable.fromAction { ChannelSettingsStore(db).save(refresh, alerts) }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ saved = true }, {
                    saving = false
                    saveFailed = true
                })
        )
    }

    override fun onCleared() {
        subscriptions.dispose()
        selection.dispose()
    }
}
