package org.schabi.newpipe.player.playqueue

import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

/** A fresh All Music request can become the active queue or one section of an existing one. */
internal class AllMusicPlayQueue(
    index: Int,
    entries: List<PlayerMediaItem>,
    progress: AllMusicProgress,
    pages: AllMusicPages? = null,
) : PlayQueue(index, entries) {
    private val section = MusicSection(entries.size, entries.size, progress, null, pages).also { music.add(it) }

    fun enqueueInto(queue: PlayQueue, next: Boolean, inOrder: Boolean) {
        // Shuffle requested from All Music belongs to this selection only. Quick enqueue
        // preserves pin order even if the destination already has shuffle enabled.
        val shuffle = when {
            isShuffled -> true
            inOrder -> false
            else -> null
        }
        queue.insertMusic(streams, section.copy(shuffle = shuffle), next)
    }

    companion object {
        fun start(batch: MusicBatch, shuffle: Boolean): PlayQueue? {
            if (batch.items.isEmpty()) return null
            return AllMusicPlayQueue(0, batch.items, batch.progress).apply {
                withMusicMode()
                if (shuffle) shuffleFromStart()
            }
        }
    }
}
