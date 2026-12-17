package org.schabi.newpipe.player.playqueue

import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.player.mediaitem.ItemKeys
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.music.ArtistAlbums
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicRecommendations
import org.schabi.newpipe.util.ExtractorHelper
import java.util.concurrent.TimeUnit
import kotlin.random.Random

internal data class CataloguePage(val items: List<InfoItem>, val next: Page?)

/** Upload and release continuations belong to different endpoints, even on the same channel. */
internal class ArtistCatalogue(
    private val opened: ChannelInfo? = null,
    private val uploads: (String, Page) -> Single<CataloguePage> = { url, page ->
        ExtractorHelper.getMoreChannelItems(ServiceList.YouTube.serviceId, url, page)
            .map { CataloguePage(it.items, it.nextPage) }
    },
    private val releases: (ListLinkHandler, Page?) -> Single<CataloguePage> = { tab, page ->
        if (page == null) {
            ExtractorHelper.getChannelTab(ServiceList.YouTube.serviceId, tab, false)
                .map { CataloguePage(it.relatedItems, it.nextPage) }
        } else {
            ExtractorHelper.getMoreChannelTabItems(ServiceList.YouTube.serviceId, tab, page)
                .map { CataloguePage(it.items, it.nextPage) }
        }
    },
) {
    private val youtube get() = ServiceList.YouTube

    fun read(cursor: ArtistCursor, order: ArtistOrder): Single<ArtistCursor> {
        val url = youtube.channelLHFactory.getUrl("channel/${cursor.channel}")
        val info = opened?.takeIf { it.id == cursor.channel }?.let { Single.just(it) }
            ?: ExtractorHelper.getChannelInfo(youtube.serviceId, url, false)
        return info.flatMap { channel ->
            if (cursor.uploads != null && cursor.more == null) {
                return@flatMap uploads(url, cursor.uploads).map { page ->
                    val tracks = MusicRecommendations.songsFromArtist(page.items, channel.name, channel.id)
                    cursor.copy(cards = cards(tracks), uploads = continuation(cursor.uploads, page.next))
                }.onErrorReturnItem(cursor.copy(uploads = null))
            }
            val source = ArtistAlbums(channel)
            val tab = source.releases
            val first = !cursor.hasMore
            val home = when {
                !first -> emptyList()
                order.albums -> source.featured
                else -> source.page()
            }
            val nextUploads = if (first && !order.albums) continuation(null, channel.nextPage) else cursor.uploads
            val fallback = cursor.copy(cards = cards(home), more = null, uploads = nextUploads, releasesPending = false)
            if (tab == null) return@flatMap Single.just(fallback)

            // Page order can start from the cards already displayed, even if Releases is slow.
            if (first && order == ArtistOrder.PAGE && (home.isNotEmpty() || nextUploads != null)) {
                return@flatMap Single.just(fallback.copy(releasesPending = true))
            }
            Single.defer { releases(tab, cursor.more) }.timeout(6, TimeUnit.SECONDS).map { page ->
                val albums = source.releases(page.items)
                val items = when {
                    albums.isEmpty() -> home
                    order.albums -> albums
                    else -> (home + albums).distinctBy { it.url }
                }
                fallback.copy(cards = cards(items), more = continuation(cursor.more, page.next))
            }.onErrorReturnItem(fallback)
        }
    }

    private fun cards(items: List<InfoItem>) = items.mapNotNull {
        when (it) {
            is PlaylistInfoItem -> ArtistCard(it.url)
            is StreamInfoItem -> ArtistCard(tracks = listOf(it.media()))
            else -> null
        }
    }

    private fun continuation(previous: Page?, next: Page?) = next?.takeIf {
        Page.isValid(it) && (previous == null || !AllMusicPages.samePage(previous, it))
    }
}

private fun StreamInfoItem.media() =
    PlayerMediaItem.forStreamInfoItem(this, MusicMode.playbackUrl(this))

/** The cursor is advanced only by commit(), after a page has won the startup race. */
internal class ArtistPages(
    private val catalogue: (ArtistCursor, ArtistOrder) -> Single<ArtistCursor> = ArtistCatalogue()::read,
    private val album: (MusicCursor.Remote) -> Single<MusicPage> = { AllMusicPages.loadPage(it) },
    private val random: Random = Random.Default,
) {
    fun start(channels: List<String>, order: ArtistOrder, limit: Int? = null): Single<MusicBatch> {
        val selection = channels.distinct().map { ArtistCursor(it) }
        val artists = if (order == ArtistOrder.RADIO) selection.shuffled(random) else selection
        return next(AllMusicProgress(emptyList(), artist = ArtistRun(order, artists, limit)), true)
    }

    // Do not let a stalled network request delay an already playable track.
    private fun <T : Any> Flowable<T>.readyFirst(race: Boolean, playable: (T) -> Boolean): Flowable<T> =
        if (!race) this else publish { shared ->
            shared.takeUntil(shared.filter { playable(it) }.take(1).delay(250, TimeUnit.MILLISECONDS))
        }

    fun next(progress: AllMusicProgress, starting: Boolean): Single<MusicBatch> = Single.defer {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        var batch = MusicBatch(emptyList(), progress)
        Single.defer {
            val state = batch.progress
            val run = checkNotNull(state.artist)
            val left = deadline - System.nanoTime()
            if (left <= 0 || run.artists.isEmpty()) {
                Single.just(MusicBatch(emptyList(), state.copy(
                    skipped = state.skipped + run.artists.size, artist = run.copy(artists = emptyList()),
                )))
            } else {
                val selected = when (run.order) {
                    ArtistOrder.RADIO -> run.artists.filterNot { it.playedRound }.take(3)
                    ArtistOrder.SONGS -> run.artists.shuffled(random).take(3)
                    ArtistOrder.SHUFFLE_ALBUMS -> run.artists.filter { it.cards.firstOrNull()?.started == true }
                        .ifEmpty { run.artists.shuffled(random).take(1) }
                    else -> run.artists.take(1)
                }
                val requests = Flowable.fromIterable(selected).flatMapSingle { cursor ->
                    Single.defer { prepare(cursor, run.order, selected.size == 1, starting) }
                        .subscribeOn(Schedulers.io())
                        .timeout(minOf(left, TimeUnit.SECONDS.toNanos(10)), TimeUnit.NANOSECONDS)
                        .onErrorReturnItem(Ready(ArtistCursor(cursor.channel), 1,
                            endedAlbum = cursor.cards.firstOrNull()?.started == true))
                }
                // Keep unfinished artists for the next turn instead of losing them to a slow connection.
                requests.readyFirst(starting && selected.size > 1) { result ->
                    result.cursor.cards.any { it.tracks.isNotEmpty() }
                }.toList().map { results -> commit(state, run, results) }
            }
        }.doOnSuccess { batch = it }
            .repeatUntil { batch.items.isNotEmpty() || batch.progress.artist!!.artists.isEmpty() }
            .lastOrError()
    }.subscribeOn(Schedulers.io())

    private data class Ready(val cursor: ArtistCursor, val failures: Int, val endedAlbum: Boolean)

    private fun prepare(cursor: ArtistCursor, order: ArtistOrder, solo: Boolean, starting: Boolean): Single<Ready> {
        val opened = if (cursor.cards.isEmpty()) catalogue(cursor, order).map {
            if (order.mix || order == ArtistOrder.SHUFFLE_ALBUMS) it.copy(cards = it.cards.shuffled(random)) else it
        } else Single.just(cursor)
        return opened.flatMap { artist ->
            // Keep a small pool for song mixes. Never expand an entire discography up front.
            val width = if (order.mix && solo) 3 else 1
            val cards = artist.cards.take(width)
            Flowable.fromIterable(cards.withIndex()).flatMapSingle { (index, card) ->
                if (card.tracks.isNotEmpty() || card.url == null) {
                    Single.just(index to card)
                } else {
                    Single.defer { album(MusicCursor.Remote(ServiceList.YouTube.serviceId, card.url, card.next)) }
                        .subscribeOn(Schedulers.io())
                        .timeout(6, TimeUnit.SECONDS)
                        .map { page ->
                            val tracks = MusicRecommendations.playableSongs(page.songs).map { it.media() }.toList()
                            val next = (page.next as? MusicCursor.Remote)?.page
                            index to card.copy(tracks = if (order.mix) tracks.shuffled(random) else tracks, next = next)
                        }.onErrorReturnItem(index to ArtistCard())
                }
            }.readyFirst(starting && cards.size > 1) { it.second.tracks.isNotEmpty() }
                .toList().map { loaded ->
                    val resolved = loaded.toMap()
                    val kept = cards.mapIndexedNotNull { index, original ->
                        val card = resolved[index] ?: return@mapIndexedNotNull original
                        card.takeIf { it.tracks.isNotEmpty() || it.next != null }
                    }
                    // Dropping an empty or failed continuation still finishes an album we began.
                    Ready(artist.copy(cards = kept + artist.cards.drop(cards.size)),
                        (cards.size - kept.size) + if (cards.isEmpty() && !artist.hasMore) 1 else 0,
                        endedAlbum = kept.isEmpty() && cards.firstOrNull()?.started == true)
                }
        }
    }

    private fun commit(state: AllMusicProgress, run: ArtistRun, results: List<Ready>): MusicBatch {
        val seen = state.seen.toMutableSet()
        val output = mutableListOf<PlayerMediaItem>()
        var left = run.remaining
        val updated = run.artists.associateByTo(linkedMapOf()) { it.channel }
        val order = run.order
        for ((source, _, endedAlbum) in results) {
            if (order.albums && endedAlbum) left = left?.minus(1)
            val cards = source.cards.toMutableList()
            // A page of an ordered release is indivisible. Radio gives each artist one song per round.
            val count = when (order) {
                ArtistOrder.RADIO -> 1
                ArtistOrder.SONGS -> if (results.size == 1) 10 else 3
                ArtistOrder.PAGE -> if (cards.firstOrNull()?.url == null) {
                    cards.takeWhile { it.url == null }.size
                } else cards.first().tracks.size
                else -> cards.firstOrNull()?.tracks?.size ?: 0
            }
            var emittedCount = 0
            while (cards.isNotEmpty() && emittedCount < count && left != 0) {
                val available = (0 until minOf(cards.size, if (order.mix) 3 else 1))
                    .filter { cards[it].tracks.isNotEmpty() }
                if (available.isEmpty()) break
                val index = if (order.mix) available.random(random) else 0
                val card = cards[index]
                val track = card.tracks.first()
                val fresh = seen.add("${track.serviceId}:${track.url}")
                if (fresh) {
                    output.add(track.withExtra(ItemKeys.ARTIST_SELECTION, true))
                    emittedCount++
                    if (!order.albums) left = left?.minus(1)
                }
                val rest = card.tracks.drop(1)
                if (rest.isEmpty() && card.next == null) {
                    cards.removeAt(index)
                    if (order.albums && (emittedCount > 0 || card.started)) left = left?.minus(1)
                    if (order.albums || order == ArtistOrder.PAGE && card.url != null) break
                } else {
                    cards[index] = card.copy(tracks = rest, started = card.started || fresh)
                }
            }
            if (cards.isEmpty() && !source.hasMore) updated.remove(source.channel)
            else updated[source.channel] = source.copy(cards = cards, playedRound = emittedCount > 0)
        }
        val remaining = when {
            left == 0 -> emptyList()
            order == ArtistOrder.RADIO && updated.values.all { it.playedRound } ->
                updated.values.shuffled(random).map { it.copy(playedRound = false) }
            else -> updated.values.toList()
        }
        if (order == ArtistOrder.SONGS) output.shuffle(random)
        return MusicBatch(output, state.copy(
            artist = run.copy(artists = remaining, remaining = left),
            seen = if (remaining.isEmpty()) emptySet() else seen,
            skipped = state.skipped + results.sumOf { it.failures },
        ))
    }
}
