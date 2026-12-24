package org.schabi.newpipe.info_list

import android.view.View
import android.widget.Toast
import com.google.android.material.snackbar.Snackbar
import org.schabi.newpipe.App
import org.schabi.newpipe.R
import org.schabi.newpipe.player.QuickQueueCorrection
import org.schabi.newpipe.player.QuickQueueCorrection.Result
import org.schabi.newpipe.player.playqueue.PlayQueue

internal object QuickEnqueueFeedback {
    @JvmStatic
    fun show(row: View, queue: PlayQueue, next: Boolean): Boolean {
        if (!row.isAttachedToWindow) return false
        val host = row.rootView.findViewById<View>(android.R.id.content) ?: return false
        val item = queue.item ?: return false
        val music = queue.isMusicMode
        val context = row.context
        val destination = context.getString(if (music) R.string.music_tab else R.string.video)
        val message = context.getString(
            if (next) R.string.queue_added_next else R.string.queue_added, destination)
        val live = App.getApp().carConnectionState.activePlayer?.playQueue
        // An idle player's first quick add can immediately become the playing item.
        val copy = live == null || live.item == item
        val action = when {
            copy && music -> R.string.queue_copy_to_video
            copy -> R.string.queue_copy_to_music
            music -> R.string.queue_move_to_video
            else -> R.string.queue_move_to_music
        }
        val correction = QuickQueueCorrection(item, music, next)
        val app = context.applicationContext
        Snackbar.make(host, message, Snackbar.LENGTH_LONG).setAction(action) {
            correction.apply(app, copy) { result ->
                val feedback = when (result) {
                    Result.CHANGED -> app.getString(R.string.queue_correction_changed)
                    Result.FAILED -> app.getString(R.string.queue_save_failed)
                    Result.COPIED -> app.getString(R.string.queue_correction_copied)
                    Result.MOVED -> app.getString(R.string.queue_correction_moved,
                        app.getString(if (music) R.string.video else R.string.music_tab))
                }
                Toast.makeText(app, feedback, Toast.LENGTH_SHORT).show()
            }
        }.show()
        return true
    }
}
