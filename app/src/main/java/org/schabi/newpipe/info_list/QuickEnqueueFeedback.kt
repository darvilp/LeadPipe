package org.schabi.newpipe.info_list

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ResultReceiver
import android.view.View
import android.widget.Toast
import com.google.android.material.snackbar.Snackbar
import org.schabi.newpipe.App
import org.schabi.newpipe.R
import org.schabi.newpipe.player.QuickQueueCorrection
import org.schabi.newpipe.player.QuickQueueCorrection.Result
import org.schabi.newpipe.player.playqueue.PlayQueue
import java.lang.ref.WeakReference

internal object QuickEnqueueFeedback {
    @JvmStatic
    fun receiver(row: View, queue: PlayQueue, next: Boolean): ResultReceiver? {
        if (!row.isAttachedToWindow) return null
        val host = WeakReference(row.rootView.findViewById<View>(android.R.id.content) ?: return null)
        val item = queue.item ?: return null
        val music = queue.isMusicMode
        val correction = QuickQueueCorrection(item, music, next)
        // A cold service may still be reading the saved queue. Offer the action only after
        // acceptance, without retaining a recycled result row or its Activity.
        return object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                val content = host.get()?.takeIf { it.isAttachedToWindow } ?: return
                val live = App.getApp().carConnectionState.activePlayer?.playQueue
                show(content, music, next, live == null || live.item == item, correction)
            }
        }
    }

    private fun show(host: View, music: Boolean, next: Boolean, copy: Boolean,
                     correction: QuickQueueCorrection) {
        val context = host.context
        val destination = context.getString(if (music) R.string.music_tab else R.string.video)
        val message = context.getString(
            if (next) R.string.queue_added_next else R.string.queue_added, destination)
        val action = when {
            copy && music -> R.string.queue_copy_to_video
            copy -> R.string.queue_copy_to_music
            music -> R.string.queue_move_to_video
            else -> R.string.queue_move_to_music
        }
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
    }
}
