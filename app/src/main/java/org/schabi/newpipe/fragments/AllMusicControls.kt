package org.schabi.newpipe.fragments

import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.isVisible
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.R
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.databinding.AllMusicControlsBinding
import org.schabi.newpipe.player.music.AllMusic
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper

/** Shared by Music and the Music & Auto filter, outside the editable playlist rows. */
internal class AllMusicControls(private val views: AllMusicControlsBinding) {
    private val context = views.root.context
    private var loading: Disposable? = null
    private var focusedAction: View? = null

    init {
        views.allMusicPlay.setOnClickListener { play(shuffle = false) }
        views.allMusicShuffle.setOnClickListener { play(shuffle = true) }
        views.allMusicEnqueue.setOnClickListener { enqueue(next = false) }
        views.allMusicEnqueue.setOnLongClickListener {
            enqueue(next = true)
            true
        }
        ViewCompat.replaceAccessibilityAction(
            views.allMusicEnqueue, AccessibilityActionCompat.ACTION_LONG_CLICK,
            context.getString(R.string.enqueue_next_stream),
        ) { view, _ -> view.performLongClick() }
        views.allMusicCancel.setOnClickListener { cancel() }
    }

    fun showFor(pins: List<LocalItem>) {
        val show = pins.asSequence().filterIsInstance<PlaylistLocalItem>()
            .filter(MusicPlaylists::canPlay).take(2).count() == 2
        if (!show) cancel()
        views.root.isVisible = show
    }

    fun cancel() {
        loading?.dispose()
        loading = null
    }

    private fun play(shuffle: Boolean) {
        val start = {
            load(shuffle) {
                NavigationHelper.playOnBackgroundPlayer(context, it, false)
            }
        }
        MusicMode.chooseQueueAction(context, {
            load(shuffle) { NavigationHelper.enqueueOnPlayer(context, it) }
        }, start)
    }

    private fun enqueue(next: Boolean) {
        load(shuffle = false) {
            NavigationHelper.quickEnqueuePlaylistOnPlayer(context, it, next)
        }
    }

    private fun load(shuffle: Boolean, play: (PlayQueue) -> Unit) {
        if (loading?.isDisposed == false) return
        setLoading(true)
        loading = AllMusic.start(context, shuffle)
            .observeOn(AndroidSchedulers.mainThread())
            .doOnSuccess { result -> result.queue?.let(play) }
            .doFinally { setLoading(false) }
            .subscribe({ result ->
                if (result.queue == null) {
                    showError()
                } else if (result.skipped > 0) {
                    val message = context.resources.getQuantityString(
                        R.plurals.all_music_skipped, result.skipped, result.skipped,
                    )
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }, { error ->
                Log.w("AllMusicControls", "Cannot start All Music", error)
                showError()
            })
    }

    private fun setLoading(active: Boolean) {
        val restoreFocus = !active && views.allMusicCancel.hasFocus()
        if (active && DeviceUtils.isTv(context)) {
            focusedAction = views.root.findFocus()
        }
        views.allMusicPlay.isEnabled = !active
        views.allMusicShuffle.isVisible = !active
        views.allMusicEnqueue.isVisible = !active
        views.allMusicProgress.isVisible = active
        views.allMusicCancel.isVisible = active
        if (active && focusedAction != null) {
            views.allMusicCancel.requestFocus()
        } else if (!active) {
            if (restoreFocus) focusedAction?.requestFocus()
            focusedAction = null
        }
    }

    private fun showError() {
        Toast.makeText(context, R.string.all_music_failed, Toast.LENGTH_SHORT).show()
    }
}
