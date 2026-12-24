package org.schabi.newpipe.player

import android.content.Context
import org.schabi.newpipe.App
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.DurableQueueStore
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueFiles
import org.schabi.newpipe.player.playqueue.QueueRecommendations
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.player.playqueue.addSelection

/** One Quick Enqueue tap. The slot ID survives reordering, metadata updates and disk restore. */
internal class QuickQueueCorrection(
    private val slot: PlayerMediaItem,
    private val fromMusic: Boolean,
    private val next: Boolean,
) {
    enum class Result { MOVED, COPIED, CHANGED, FAILED }

    private val toMusic = !fromMusic

    fun apply(context: Context, copy: Boolean, done: (Result) -> Unit) {
        val connection = App.getApp().carConnectionState
        val player = connection.activePlayer
        val live = player?.playQueue
        // A projected Video edit can go straight to disk without starting either player.
        if (live == null && copy) {
            var result = Result.CHANGED
            DurableQueueStore.edit(context, toMusic, { files ->
                if (files.read(fromMusic)?.entries?.contains(slot) == true) {
                    result = if (saveDestination(files)) Result.COPIED else Result.FAILED
                }
                result == Result.COPIED
            }) { done(result) }
            return
        }
        if (live == null || live.isDisposed) return done(Result.CHANGED)
        if (live.isMusicMode == fromMusic) {
            if (live.indexOf(slot) < 0) return done(Result.CHANGED)
            DurableQueueStore.edit(context, toMusic, ::saveDestination) { saved ->
                if (!saved) return@edit done(Result.FAILED)
                // Playback may have advanced or switched queues while the write was in flight.
                if (copy || connection.activePlayer?.playQueue !== live) done(Result.COPIED)
                else done(removePending(live))
            }
        } else {
            val revision = DurableQueueStore.revision(fromMusic)
            DurableQueueStore.read(context, fromMusic) { source ->
                if (source == null || slot !in source.entries || live.isDisposed ||
                    revision != DurableQueueStore.revision(fromMusic) ||
                    connection.activePlayer?.playQueue !== live
                ) return@read done(Result.CHANGED)
                val accepted = addTo(live)
                if (copy) return@read done(Result.COPIED)
                // Queue the checkpoint before removing the saved slot. A failed checkpoint
                // must leave the original available even if the app exits immediately.
                player.queueCheckpoint.save()
                DurableQueueStore.edit(context, fromMusic, {
                    removeSaved(it, accepted)
                }) { done(if (it) Result.MOVED else Result.COPIED) }
            }
        }
    }

    internal fun addTo(target: PlayQueue): PlayerMediaItem {
        require(target.isMusicMode == toMusic)
        val key = QueueRecommendations.key(slot.serviceId, slot.url)
        // A suggestion can disappear on the next manual enqueue. Replace it with a real slot.
        target.streams.firstOrNull {
            it.serviceId == slot.serviceId &&
                (it.url == slot.url || QueueRecommendations.key(it.serviceId, it.url) == key) &&
                !target.isUnplayedAutomaticTail(it)
        }?.let { return it }
        val incoming = SinglePlayQueue(slot, toMusic)
        target.addSelection(incoming, next, false)
        return checkNotNull(incoming.item)
    }

    internal fun removePending(source: PlayQueue): Result {
        val index = source.indexOf(slot)
        if (source.isDisposed || index < 0 || index == source.index) return Result.COPIED
        source.remove(index)
        return Result.MOVED
    }

    internal fun saveDestination(files: QueueFiles): Boolean {
        val saved = files.read(toMusic)
        val queue = saved?.let(PlayQueue::restore)
        val target = queue ?: SinglePlayQueue(slot, toMusic)
        val accepted = if (queue == null) target.item else addTo(queue)
        return files.write(toMusic, target.snapshot(saved?.positionMs ?: 0, saved?.repeatMode ?: 0)) &&
            files.read(toMusic)?.entries?.contains(accepted) == true
    }

    internal fun removeSaved(files: QueueFiles, accepted: PlayerMediaItem): Boolean {
        if (files.read(toMusic)?.entries?.contains(accepted) != true) return false
        val saved = files.read(fromMusic) ?: return false
        val queue = PlayQueue.restore(saved) ?: return false
        val index = queue.indexOf(slot)
        if (index < 0) return false
        queue.remove(index)
        val position = if (saved.selectedId == slot.uuid) 0 else saved.positionMs
        return files.write(fromMusic, queue.snapshot(position, saved.repeatMode))
    }
}
