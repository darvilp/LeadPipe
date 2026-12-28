package org.schabi.newpipe.player

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.App
import org.schabi.newpipe.QueueItemMenuUtil
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.ActivityPlayerQueueControlBinding
import org.schabi.newpipe.local.playlist.TrackFinder
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.playqueue.DurableQueueStore
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.PlayQueueAdapter
import org.schabi.newpipe.player.playqueue.PlayQueueItemBuilder
import org.schabi.newpipe.player.playqueue.PlayQueueItemHolder
import org.schabi.newpipe.player.playqueue.PlayQueueItemTouchCallback
import org.schabi.newpipe.player.playqueue.QueueSnapshot
import org.schabi.newpipe.util.DeviceUtils

/** A tab selection only changes what's displayed. The service still owns the live queue. */
internal class QueueSwitcher(
    private val activity: PlayQueueActivity,
    binding: ActivityPlayerQueueControlBinding,
    state: Bundle?,
) {
    private val liveList = binding.playQueue
    private val tabs = binding.queueTabs
    private val panel = binding.queueEmptyState
    private var selected = (state ?: activity.intent.extras)?.let {
        if (it.containsKey(MusicMode.ARG_ENABLED)) it.getBoolean(MusicMode.ARG_ENABLED) else null
    }
    private var changes: Disposable? = null
    private var preview: PlayQueue? = null
    private var touch: ItemTouchHelper? = null
    private var generation = 0
    private var version = 0L
    private var loadedMusic: Boolean? = null
    private var flushDrag: (() -> Unit)? = null
    private var observed: PlayQueue? = null
    private var liveUpdates: Disposable? = null
    private val live get() = activity.player?.playQueue?.takeUnless { it.isDisposed || it.isEmpty }

    init {
        tabs.addTab(tabs.newTab().setIcon(R.drawable.ic_tv).setText(R.string.video))
        tabs.addTab(tabs.newTab().setIcon(R.drawable.ic_music_note).setText(R.string.music_tab))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val music = tab.position == 1
                if (selected != music) {
                    selected = music
                    activity.refreshQueue()
                }
            }
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
        })
        panel.restoreSavedQueue.setOnClickListener { preview?.let { resume(it, null) } }
        panel.savedClear.setOnClickListener { preview?.let(::confirmClear) }
    }

    private fun displayed() = preview ?: live?.takeIf { it.isMusicMode == selected }

    fun canSearch() = displayed()?.isEmpty == false

    fun search() {
        val queue = displayed() ?: return
        val items = queue.streams.toList()
        val choices = items.mapIndexed { index, item ->
            TrackFinder.Row(index + 1, item.title, item.uploader)
        }
        TrackFinder.show(activity, R.string.search_queue, choices) { offset ->
            // Playback can advance, shuffle or refill while the dialog is open.
            val shown = displayed() ?: return@show
            if (shown.isMusicMode != queue.isMusicMode) return@show
            val index = shown.streams.indexOfFirst { it.uuid == items[offset].uuid }
            if (index < 0) return@show
            val list = if (shown === preview) panel.savedItems else liveList
            (list.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)
                ?.scrollToPositionWithOffset(index, 0) ?: list.scrollToPosition(index)
        }
    }

    fun start() {
        changes = DurableQueueStore.changes().subscribe { music ->
            if (live?.isMusicMode != music) load(music)
        }
    }

    fun stop() {
        changes?.dispose()
        changes = null
        observeLive(null)
        releasePreview()
    }

    fun save(state: Bundle) {
        selected?.let { state.putBoolean(MusicMode.ARG_ENABLED, it) }
    }

    fun open(intent: Intent) {
        selected = intent.extras?.takeIf { it.containsKey(MusicMode.ARG_ENABLED) }
            ?.getBoolean(MusicMode.ARG_ENABLED)
        activity.refreshQueue()
    }

    private fun select(music: Boolean) {
        selected = music
        tabs.getTabAt(if (music) 1 else 0)?.select()
    }

    private fun observeLive(queue: PlayQueue?) {
        if (observed === queue) return
        observed = queue
        liveUpdates?.dispose()
        if (queue == null) return
        val music = queue.isMusicMode
        count(music, queue.size())
        liveUpdates = queue.broadcastReceiver?.map { queue.size() }?.distinctUntilChanged()
            ?.subscribe { size -> count(music, size) }
        if (selected == music) load(!music)
    }

    fun showingLive(): Boolean {
        val queue = live ?: return false
        if (selected == null) select(queue.isMusicMode)
        observeLive(queue)
        if (selected != queue.isMusicMode) return false
        if (loadedMusic != null) releasePreview()
        return true
    }

    fun showSaved() {
        if (changes == null) return
        if (live == null) observeLive(null)
        val music = selected
        if (music == null) {
            val token = ++generation
            DurableQueueStore.readPreferred(activity) { saved ->
                if (generation != token || selected != null || live != null) return@readPreferred
                select(saved?.takeIf { it.selectedId != null }?.musicMode
                    ?: DurableQueueStore.preferred(activity))
                activity.refreshQueue()
            }
        } else {
            select(music)
            if (loadedMusic != music) {
                releasePreview()
                if (live == null) load(!music)
                load(music)
            }
        }
    }

    private fun count(music: Boolean, size: Int) {
        val label = activity.getString(if (music) R.string.music_tab else R.string.video)
        val tab = tabs.getTabAt(if (music) 1 else 0) ?: return
        val title = activity.getString(R.string.queue_count, label, size)
        if (tab.text != title) tab.text = title
    }

    private fun load(music: Boolean) {
        val revision = DurableQueueStore.revision(music)
        DurableQueueStore.read(activity, music) { saved ->
            if (changes == null || live?.isMusicMode == music ||
                revision != DurableQueueStore.revision(music)) return@read
            count(music, saved?.entries?.size ?: 0)
            if (selected != music) return@read
            releasePreview()
            loadedMusic = music
            version = revision
            if (saved != null) showPreview(saved)
        }
    }

    private fun releasePreview() {
        finishDrag()
        loadedMusic = null
        generation++
        touch?.attachToRecyclerView(null)
        touch = null
        (panel.savedItems.adapter as? PlayQueueAdapter)?.dispose()
        panel.savedItems.adapter = null
        preview?.dispose()
        preview = null
        panel.savedActions.isVisible = false
        panel.savedItems.isVisible = false
        panel.queueEmptyMessage.setText(R.string.play_queue_empty)
    }

    private fun current(queue: PlayQueue): Boolean = preview === queue &&
        version == DurableQueueStore.revision(queue.isMusicMode) &&
        live?.isMusicMode != queue.isMusicMode &&
        App.getApp().carConnectionState.activePlayer?.playQueue?.isMusicMode != queue.isMusicMode

    private fun finishDrag() {
        val save = flushDrag
        flushDrag = null
        save?.invoke()
    }

    private fun resume(queue: PlayQueue, id: String?) {
        finishDrag()
        if (!current(queue)) return
        if (!queue.isMusicMode && DeviceUtils.isUsingFromAndroidAuto()) {
            message(R.string.queue_car_music_only)
            return
        }
        DurableQueueStore.resume(activity, queue.isMusicMode, id, { current(queue) }) { started ->
            if (changes != null && preview === queue) {
                if (started) activity.connectOrShowSavedQueue() else message(R.string.queue_resume_failed)
            }
        }
    }

    private fun confirmClear(queue: PlayQueue) {
        val revision = version
        val label = activity.getString(if (queue.isMusicMode) R.string.music_tab else R.string.video)
        AlertDialog.Builder(activity)
            .setMessage(activity.getString(R.string.queue_clear_saved, label))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ ->
                if (current(queue) && revision == version) {
                    persist(queue, QueueSnapshot.EMPTY)
                } else message(R.string.play_queue_remove_before_current_stale)
            }.show()
    }

    private fun persist(queue: PlayQueue, snapshot: QueueSnapshot) {
        val music = queue.isMusicMode
        DurableQueueStore.cancelLauncherRestore()
        DurableQueueStore.write(activity, music, snapshot, snapshot.selectedId == null) { success ->
            if (!success && changes != null) {
                message(R.string.queue_save_failed)
                load(music)
            }
        }
        version = DurableQueueStore.revision(music)
        count(music, snapshot.entries.size)
        if (snapshot.selectedId == null) releasePreview() else summary(queue, snapshot.positionMs)
    }

    private fun summary(queue: PlayQueue, position: Long) {
        panel.queueEmptyMessage.text = activity.getString(R.string.play_queue_time_summary,
            PlayerHelper.getTimeString(position.toInt()), queue.item?.title)
    }

    private fun message(text: Int) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

    private fun showPreview(saved: QueueSnapshot) {
        val queue = PlayQueue.restore(saved) ?: return
        preview = queue
        queue.init()
        panel.savedActions.isVisible = true
        panel.savedItems.isVisible = true
        panel.restoreSavedQueue.setText(if (queue.isMusicMode) R.string.queue_resume_music
            else R.string.queue_resume_video)
        summary(queue, saved.positionMs)
        var position = saved.positionMs
        fun edit(action: () -> Unit) {
            if (!current(queue)) return
            val selectedId = queue.item?.uuid
            action()
            if (queue.item?.uuid != selectedId) position = 0
            persist(queue, queue.snapshot(position, saved.repeatMode))
        }
        val adapter = PlayQueueAdapter(activity, queue)
        panel.savedItems.adapter = adapter
        activity.invalidateOptionsMenu()
        panel.savedItems.scrollToPosition(queue.index)
        touch = ItemTouchHelper(object : PlayQueueItemTouchCallback() {
            override fun onMove(sourceIndex: Int, targetIndex: Int) {
                if (!current(queue)) return
                queue.move(sourceIndex, targetIndex)
                // A long drag may cross dozens of rows. Save just the final order.
                flushDrag = {
                    if (current(queue)) persist(queue, queue.snapshot(position, saved.repeatMode))
                }
            }
            override fun onSelectedChanged(holder: RecyclerView.ViewHolder?, state: Int) {
                super.onSelectedChanged(holder, state)
                if (state == ItemTouchHelper.ACTION_STATE_IDLE) finishDrag()
            }
            override fun onSwiped(index: Int) = edit { queue.remove(index) }
        }).also { it.attachToRecyclerView(panel.savedItems) }
        adapter.setSelectedListener(object : PlayQueueItemBuilder.OnSelectedListener {
            override fun selected(item: PlayerMediaItem, view: View) = resume(queue, item.uuid)
            override fun held(item: PlayerMediaItem, view: View) {
                QueueItemMenuUtil.openPopupMenu(item, view, false, activity.supportFragmentManager,
                    activity, queue.isMusicMode, { edit { queue.remove(queue.indexOf(item)) } }, null)
            }
            override fun onStartDrag(viewHolder: PlayQueueItemHolder) {
                if (current(queue)) touch?.startDrag(viewHolder)
            }
        })
    }
}
