package org.schabi.newpipe.player

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.schabi.newpipe.R
import java.util.function.Supplier

object QueueClearDialog {
    @JvmStatic
    @JvmOverloads
    fun show(context: Context, currentPlayer: Supplier<Player?>, onCleared: Runnable = Runnable {}): Boolean {
        val player = currentPlayer.get() ?: return false
        val queue = player.playQueue?.takeUnless { it.isEmpty || it.isDisposed } ?: return false

        AlertDialog.Builder(context)
            .setTitle(R.string.play_queue_stop_and_clear)
            .setMessage(R.string.clear_play_queue_confirmation)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ ->
                if (currentPlayer.get() !== player || player.playQueue !== queue || queue.isDisposed) {
                    Toast.makeText(context, R.string.play_queue_remove_before_current_stale,
                        Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                player.queueCheckpoint.clear { cleared ->
                    if (cleared) {
                        player.service.stopService()
                        onCleared.run()
                    } else if (currentPlayer.get() === player) {
                        Toast.makeText(context, R.string.clear_play_queue_failed,
                            Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
        return true
    }
}
