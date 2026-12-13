package org.schabi.newpipe.player.playqueue

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

/** Fetch on the playback service's queue, independent of the screen and recommendation settings. */
internal class AllMusicPlayQueue(
    index: Int,
    entries: List<PlayerMediaItem>,
    progress: AllMusicProgress,
    @Transient private val pages: AllMusicPages? = null,
) : PlayQueue(index, entries) {
    var progress = progress
        private set

    @Transient private var loading: Disposable? = null
    @Transient private var endedWhileLoading: String? = null

    override fun isComplete() = progress.pending.isEmpty()
    override fun isFullyLoaded() = isComplete && progress.skipped == 0

    fun refillIfNeeded() {
        if (size() - index - 1 <= 8) fetch()
    }

    fun onTrackEnded() {
        if (!isComplete && index == size() - 1) endedWhileLoading = item?.uuid
    }

    override fun fetch() {
        if (isComplete || isDisposed || loading?.isDisposed == false) return
        loading = (pages ?: AllMusicPages()).next(progress, isShuffled)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ batch ->
                if (isDisposed) return@subscribe
                progress = batch.progress
                val advance = endedWhileLoading != null && endedWhileLoading == item?.uuid &&
                    index == size() - 1 && batch.items.isNotEmpty()
                append(batch.items)
                if (advance) offsetIndex(1)
                if (isComplete || batch.items.isNotEmpty()) endedWhileLoading = null
            }, {
                // Individual source failures are handled by the pager. Never strand playback
                // on an incomplete queue if combining the page itself fails.
                progress = progress.copy(pending = emptyList(), skipped = progress.skipped + 1)
                append()
            })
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

    override fun dispose() {
        loading?.dispose()
        loading = null
        endedWhileLoading = null
        super.dispose()
    }
}
