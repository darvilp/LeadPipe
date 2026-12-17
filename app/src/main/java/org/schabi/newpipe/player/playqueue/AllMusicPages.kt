package org.schabi.newpipe.player.playqueue

import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.App
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.util.ExtractorHelper
import java.util.concurrent.TimeUnit

/** One local slice or one extractor response per selected source. */
internal data class MusicPage(val songs: List<StreamInfoItem>, val next: MusicCursor? = null)

internal data class MusicBatch(val items: List<PlayerMediaItem>, val progress: AllMusicProgress)

internal class AllMusicPages(
    private val read: (MusicCursor) -> Single<MusicPage> = { loadPage(it) },
) {
    fun first(pins: List<MusicCursor>, shuffle: Boolean) =
        next(AllMusicProgress(pins), shuffle, starting = true)

    /** Keep going through failed, empty or duplicate-only pages without issuing empty queue edits. */
    fun next(progress: AllMusicProgress, shuffle: Boolean, starting: Boolean = false): Single<MusicBatch> =
        if (progress.artist != null) ArtistPages().next(progress, starting) else Single.defer {
            val clock = Schedulers.computation()
            val deadline = clock.now(TimeUnit.MILLISECONDS) + 15_000
            var batch = MusicBatch(emptyList(), progress)
            Single.defer {
                val left = deadline - clock.now(TimeUnit.MILLISECONDS)
                val state = batch.progress
                // Bound the wait through a run of offline lists. Keep pins after the next
                // local list eligible for a fresh attempt on a later refill.
                val available = if (left > 0) state else {
                    val tail = state.pending.dropWhile { it is MusicCursor.Remote }
                    state.copy(pending = tail, skipped = state.skipped + state.pending.size - tail.size)
                }
                load(available, shuffle, starting, left)
            }.doOnSuccess { batch = it }
                .repeatUntil { batch.items.isNotEmpty() || batch.progress.pending.isEmpty() }
                .lastOrError()
        }

    private fun load(
        progress: AllMusicProgress,
        shuffle: Boolean,
        starting: Boolean,
        remainingMs: Long,
    ): Single<MusicBatch> {
        val sources = progress.pending
        val selection = if (shuffle && remainingMs > 0) {
            sources.indices.shuffled().take(SHUFFLE_SOURCES)
        } else sources.indices.take(1)
        val pages = Flowable.fromIterable(selection).flatMapSingle { index ->
            val cursor = sources[index]
            val timeout = if (cursor is MusicCursor.Remote) minOf(6_000, remainingMs) else 6_000
            Single.defer { read(cursor) }
                .subscribeOn(Schedulers.io())
                .timeout(timeout, TimeUnit.MILLISECONDS)
                .onErrorReturnItem(MusicPage(emptyList()))
                .map { index to it }
        }
        // A slow member of the first shuffle pool must not hold up playable results.
        // Unfinished requests keep their original cursor for a later refill.
        val ready = if (starting && selection.size > 1) pages.publish { shared ->
            shared.takeUntil(shared.filter { it.second.songs.isNotEmpty() }
                .take(1).delay(250, TimeUnit.MILLISECONDS))
        } else pages

        return ready.toMap({ it.first }, { it.second })
            .observeOn(Schedulers.io())
            .map { loaded ->
                val seen = HashSet(progress.seen)
                val items = mutableListOf<PlayerMediaItem>()
                var skipped = progress.skipped
                val pending = sources.mapIndexedNotNull { index, cursor ->
                    val page = loaded[index] ?: return@mapIndexedNotNull cursor
                    if (page.songs.isEmpty() && page.next == null) skipped++
                    for (track in page.songs) {
                        val url = MusicMode.playbackUrl(track)
                        if (seen.add("${track.serviceId}:$url")) {
                            items.add(PlayerMediaItem.forStreamInfoItem(track, url))
                        }
                    }
                    page.next
                }
                val history = if (pending.isEmpty()) emptySet() else seen
                MusicBatch(items, AllMusicProgress(pending, history, skipped))
            }
    }

    companion object {
        private const val LOCAL_PAGE_SIZE = 32
        private const val SHUFFLE_SOURCES = 3

        fun localPin(id: Long, count: Long, shuffle: Boolean): MusicCursor.Local {
            val lastStart = count.coerceIn(LOCAL_PAGE_SIZE.toLong(), Int.MAX_VALUE.toLong()).toInt() - LOCAL_PAGE_SIZE
            val start = if (shuffle) (0..lastStart).random() else 0
            return MusicCursor.Local(id, offset = start, wrapAt = start)
        }

        fun loadPage(cursor: MusicCursor, db: AppDatabase? = null): Single<MusicPage> = when (cursor) {
            is MusicCursor.Local -> {
                val database = db ?: NewPipeDatabase.getInstance(App.getApp())
                val wrapped = cursor.offset < cursor.wrapAt
                val limit = if (wrapped) minOf(LOCAL_PAGE_SIZE, cursor.wrapAt - cursor.offset) else LOCAL_PAGE_SIZE
                database.playlistStreamDAO().getStreamPage(cursor.id, cursor.offset, limit + 1)
                    .map { rows ->
                        val nextOffset = cursor.offset + limit
                        val more = when {
                            wrapped && nextOffset == cursor.wrapAt -> null
                            rows.size > limit -> cursor.copy(offset = nextOffset)
                            !wrapped && cursor.wrapAt > 0 -> cursor.copy(offset = 0)
                            else -> null
                        }
                        MusicPage(rows.take(limit).map { it.toStreamInfoItem() }, more)
                    }
            }
            is MusicCursor.Remote -> if (cursor.page == null) {
                ExtractorHelper.getPlaylistInfo(cursor.service, cursor.url, false).map { info ->
                    // Endless mixes must yield to the next pin after their first page.
                    val next = if (info.streamCount != ListExtractor.ITEM_COUNT_INFINITE &&
                        Page.isValid(info.nextPage)
                    ) cursor.copy(url = info.url, page = info.nextPage) else null
                    MusicPage(info.relatedItems, next)
                }
            } else {
                ExtractorHelper.getMorePlaylistItems(cursor.service, cursor.url, cursor.page).map { info ->
                    val next = info.nextPage?.takeIf { Page.isValid(it) && !samePage(cursor.page, it) }
                    MusicPage(info.items, next?.let { cursor.copy(page = it) })
                }
            }
        }

        fun samePage(a: Page, b: Page) = a.url == b.url && a.id == b.id && a.ids == b.ids &&
            a.cookies == b.cookies && a.body.contentEquals(b.body)
    }
}
