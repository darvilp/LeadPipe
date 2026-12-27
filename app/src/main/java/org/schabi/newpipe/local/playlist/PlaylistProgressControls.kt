package org.schabi.newpipe.local.playlist

import android.view.Menu
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.database.playlist.PlaylistLastView
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.databinding.LocalPlaylistHeaderBinding
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.NavigationHelper

/** A playlist-wide action always uses the complete sorted list, even during a text search. */
internal class PlaylistProgressControls(
    private val activity: AppCompatActivity,
    private val header: LocalPlaylistHeaderBinding,
    private val adapter: LocalItemListAdapter,
) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
    private var lastViews = emptyMap<Long, Long>()
    private var music = false
    private var progress: PlaylistProgress? = null
    private var menu: Menu? = null

    init {
        header.showAllVideos.setOnClickListener { filter(false) }
        header.continuePlaylist.setOnClickListener { play(continueFromHere = true) }
    }

    fun onHistory(views: List<PlaylistLastView>) {
        lastViews = views.associate { it.streamId to it.lastViewed }
        refresh()
    }

    fun modeChanged(isMusic: Boolean) {
        music = isMusic
        refresh()
    }

    private fun enabled(key: Int, default: Boolean = true) =
        prefs.getBoolean(activity.getString(key), default)

    private fun calculate(): PlaylistProgress? {
        if (music || !enabled(R.string.enable_watch_history_key)) return null
        val rows = adapter.itemsList.filterIsInstance<PlaylistStreamEntry>()
        if (rows.isEmpty()) return null
        return PlaylistProgress(rows, lastViews, enabled(R.string.enable_playback_resume_key) &&
            !enabled(R.string.always_start_from_beginning_key, false))
    }

    fun refresh() {
        val current = calculate()
        progress = current
        if (current == null || current.complete || current.watched == 0) {
            filter(false)
        } else {
            menu?.let(::prepare)
        }
        header.playlistProgress.isVisible = current?.started == true
        if (current == null || !current.started) return

        with(header) {
            watchedCount.text = activity.getString(R.string.playlist_progress_count, current.watched, current.total)
            watchedBar.max = current.total
            watchedBar.progress = current.watched
            timeLeft.text = when {
                current.complete -> activity.getString(R.string.playlist_progress_done)
                current.secondsLeft == 0L -> ""
                else -> activity.getString(R.string.playlist_progress_left,
                    Localization.getDurationString(current.secondsLeft, current.durationKnown, false))
            }
            continuePlaylist.isVisible = !current.complete
            if (current.complete) return
            val remaining = current.remaining.size
            continueTitle.text = current.next?.let { index ->
                activity.getString(R.string.playlist_progress_continue, index + 1,
                    current.target?.streamEntity?.title)
            } ?: activity.resources.getQuantityString(R.plurals.playlist_watch_remaining, remaining, remaining)
            continueTime.isVisible = current.resumeMs > 0
            continueTime.text = Localization.getDurationString(current.resumeMs / 1000)
        }
    }

    fun prepare(menu: Menu) {
        this.menu = menu
        val current = progress
        val active = current != null && current.started && !current.complete
        menu.findItem(R.id.playlist_play_remaining)?.isVisible = active
        menu.findItem(R.id.playlist_enqueue_remaining)?.isVisible = active
        menu.findItem(R.id.playlist_unfinished_only)?.apply {
            isVisible = active && current.watched > 0
            setTitle(if (adapter.isUnfinishedOnly) R.string.playlist_show_all else R.string.playlist_unfinished_only)
        }
    }

    private fun filter(unfinished: Boolean) {
        adapter.setUnfinishedOnly(unfinished)
        header.showAllVideos.isVisible = unfinished
        menu?.let(::prepare)
    }

    fun showAll() = filter(false)

    fun select(id: Int): Boolean {
        when (id) {
            R.id.playlist_play_remaining -> play()
            R.id.playlist_enqueue_remaining -> play(enqueue = true)
            R.id.playlist_unfinished_only -> filter(!adapter.isUnfinishedOnly)
            else -> return false
        }
        return true
    }

    private fun play(continueFromHere: Boolean = false, enqueue: Boolean = false) {
        val queue = calculate()?.queue(continueFromHere) ?: return
        if (enqueue) {
            NavigationHelper.quickEnqueuePlaylistOnPlayer(activity, queue, false)
        } else {
            NavigationHelper.playOnMainPlayer(activity, queue)
        }
    }
}
