package org.schabi.newpipe.player.playqueue

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import java.io.Serializable

/**
 * A gap immediately after the loaded songs. Keeping it outside the media list means
 * the player, Android Auto and queue adapters only ever see real, playable entries.
 * originalEnd is the same gap in the pre-shuffle order. A null shuffle follows the player.
 */
internal data class MusicSection(
    var end: Int,
    var originalEnd: Int,
    var progress: AllMusicProgress,
    val shuffle: Boolean?,
    @Transient val pages: AllMusicPages? = null,
) : Serializable {
    @Transient private var loading: Disposable? = null

    // A removed neighbor can sit on either side of the same gap. Undo restores that side.
    @Transient var undoAfter = false
    @Transient var undoAfterOriginal = false

    val pending get() = progress.pending.isNotEmpty() || !progress.artist?.artists.isNullOrEmpty()

    // An explicit Shuffle applies even when the destination queue itself is ordered.
    fun orderPage(items: List<PlayerMediaItem>) = if (shuffle == true) items.shuffled() else items

    fun fetch(queue: PlayQueue) {
        if (loading?.isDisposed == false || queue.isDisposed) return
        loading = (pages ?: AllMusicPages()).next(progress, shuffle ?: queue.isShuffled)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ batch ->
                queue.insertMusicPage(this, batch)
            }, {
                // Per-source failures are handled by the pager. A failed merge must also
                // release the gap so that a later manual addition can play.
                val failed = AllMusicProgress(emptyList(), skipped = progress.skipped + 1,
                    artist = progress.artist?.copy(artists = emptyList()))
                queue.insertMusicPage(this, MusicBatch(emptyList(), failed))
            })
    }

    fun cancel() {
        loading?.dispose()
        loading = null
    }
}

/** Queue-owned positions. All mutations run under the same lock as the corresponding queue edit. */
internal class MusicSections : Serializable {
    private val sections = mutableListOf<MusicSection>()

    fun add(section: MusicSection, next: Boolean = false) {
        // Two gaps coincide when Enqueue next interrupts a selection on its last loaded song.
        val at = sections.indexOfFirst { it.end > section.end || next && it.end == section.end }
        if (at < 0) sections.add(section) else sections.add(at, section)
    }

    fun restore(saved: List<MusicSection>) {
        saved.mapTo(sections) { it.copy() }
        sections.sortBy { it.end }
    }

    fun snapshot() = sections.map { it.copy(pages = null) }
    fun dispose() = sections.forEach { it.cancel() }
    fun hasMusic() = sections.isNotEmpty()
    fun hasPending() = sections.any { it.pending }
    fun artistTail(size: Int) = sections.lastOrNull()?.let {
        it.end == size && it.progress.artist != null
    } == true
    fun hasSkipped() = sections.any { it.progress.skipped > 0 }
    fun at(index: Int) = sections.any { it.pending && it.end == index }

    fun fetch(queue: PlayQueue, nearOnly: Boolean): Boolean {
        // A deliberate jump over a section must not drain its entire backlog.
        val next = sections.firstOrNull { it.pending && (it.end > queue.index || queue.isEmpty) }
            ?: if (nearOnly) null else sections.firstOrNull { it.pending }
        if (next == null || (nearOnly && next.end - queue.index - 1 > 8)) return false
        next.fetch(queue)
        return true
    }

    // Next takes precedence over a gap at the same position. Appending to the end
    // leaves all earlier gaps in place. A refill advances its own gap and later ones.
    fun insert(index: Int, original: Int, count: Int, before: Boolean, page: MusicSection?) {
        var shiftEqual = before
        for (section in sections) {
            if (section === page) shiftEqual = true
            if (section.end > index || shiftEqual && section.end == index) section.end += count
            if (section.originalEnd > original || shiftEqual && section.originalEnd == original) {
                section.originalEnd += count
            }
        }
    }

    fun rememberRemoval(index: Int, original: Int) {
        for (section in sections) {
            section.undoAfter = index >= section.end
            section.undoAfterOriginal = original >= section.originalEnd
        }
    }

    fun undo(index: Int, original: Int) {
        for (section in sections) {
            if (index < section.end || index == section.end && !section.undoAfter) section.end++
            if (original < section.originalEnd || original == section.originalEnd && !section.undoAfterOriginal) {
                section.originalEnd++
            }
        }
    }

    fun remove(index: Int, original: Int) {
        for (section in sections) {
            if (index < section.end) section.end--
            if (original in 0 until section.originalEnd) section.originalEnd--
        }
    }

    fun move(from: Int, to: Int, shuffled: Boolean) {
        for (section in sections) {
            if (from < section.end && to >= section.end) section.end--
            else if (from >= section.end && to < section.end) section.end++
            if (!shuffled) section.originalEnd = section.end
        }
    }

    fun trimPrefix(count: Int, backup: List<PlayerMediaItem>?, removed: Set<PlayerMediaItem>) {
        // Removing everything before the current track also removes unread songs there.
        sections.removeAll { section ->
            val trimmed = section.end <= count
            if (trimmed) section.cancel()
            trimmed
        }
        for (section in sections) {
            section.end -= count
            section.originalEnd = if (backup == null) section.end else {
                backup.subList(0, section.originalEnd).count { it !in removed }
            }
        }
    }

    fun unshuffle() {
        sections.forEach {
            it.end = it.originalEnd
            it.undoAfter = it.undoAfterOriginal
        }
        sections.sortBy { it.end }
    }
}
