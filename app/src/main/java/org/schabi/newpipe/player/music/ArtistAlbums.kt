package org.schabi.newpipe.player.music

import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.linkhandler.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.ExtractorHelper
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Build a Music queue exclusively from the selected artist's channel. */
internal class ArtistAlbums(private val channel: ChannelInfo) {
    private val releases = releasesTab(channel)
    private val featured = albums(channel.featuredItems, fromReleases = false)
    private val tracks = MusicRecommendations.songsFromArtist(
        channel.relatedItems.orEmpty(), channel.name, channel.id,
    )

    val canPlay get() = releases != null || featured.isNotEmpty() || tracks.isNotEmpty()
    val canShuffleAlbums get() = releases != null || featured.size > 1

    data class Result(val queue: PlayQueue?, val skippedAlbums: Int)

    fun load(
        shuffleAlbums: Boolean,
        random: Random = Random.Default,
        loadReleases: (ListLinkHandler) -> Single<List<InfoItem>> = {
            ExtractorHelper.getChannelTabItems(channel.serviceId, it)
        },
        loadTracks: (PlaylistInfoItem) -> Single<List<StreamInfoItem>> = {
            ExtractorHelper.getPlaylistTracks(it.serviceId, it.url)
        },
    ): Single<Result> {
        val catalog = if (releases == null) {
            Single.just(featured)
        } else {
            Single.defer { loadReleases(releases) }
                .timeout(30, TimeUnit.SECONDS)
                .map { albums(it, fromReleases = true).ifEmpty { featured } }
                .onErrorResumeNext { error ->
                    if (featured.isEmpty()) Single.error(error) else Single.just(featured)
                }
        }
        return catalog.flatMap { albums ->
            if (albums.isEmpty()) {
                return@flatMap Single.just(Result(MusicMode.queueFor(tracks), 0))
            }
            // Fetch a few albums concurrently, but emit each complete album in the chosen order.
            val order = if (shuffleAlbums) albums.shuffled(random) else albums
            Flowable.fromIterable(order).concatMapEager({ album ->
                Single.defer { loadTracks(album) }
                    .subscribeOn(Schedulers.io())
                    .timeout(30, TimeUnit.SECONDS)
                    .map { MusicRecommendations.playableSongs(it).toList() }
                    .onErrorReturnItem(emptyList())
                    .toFlowable()
            }, 3, 1).toList().map { batches ->
                Result(MusicMode.queueFor(batches.flatten()), batches.count { it.isEmpty() })
            }
        }.subscribeOn(Schedulers.io())
    }

    private fun albums(items: List<InfoItem>, fromReleases: Boolean): List<PlaylistInfoItem> {
        val seen = mutableSetOf<String>()
        return items.filterIsInstance<PlaylistInfoItem>().filter { item ->
            if (item.serviceId != channel.serviceId ||
                item.streamCount == ListExtractor.ITEM_COUNT_INFINITE ||
                (item.playlistType != null && item.playlistType != PlaylistInfo.PlaylistType.NORMAL)
            ) return@filter false
            val id = try {
                ServiceList.YouTube.playlistLHFactory.getId(item.url)
            } catch (_: ParsingException) {
                return@filter false
            }
            if (YoutubeParsingHelper.isYoutubeMixId(id)) return@filter false
            // Featured shelves may include recommendations, mixes and other artists.
            if (!fromReleases && !belongsToArtist(item, id)) return@filter false
            seen.add(id)
        }
    }

    private fun belongsToArtist(item: PlaylistInfoItem, id: String): Boolean {
        if (item.uploaderId == channel.id) return true
        if (item.uploaderName.isBlank()) {
            return item.uploaderId.isNullOrBlank() && id.startsWith("OLAK5uy_")
        }
        val artist = MusicRecommendations.artistName(channel.name)
        val credits = MusicRecommendations.artistName(item.uploaderName)
        return credits.equals(artist, ignoreCase = true) || credits.split(", ").any {
            artist.equals(MusicRecommendations.artistName(it), ignoreCase = true)
        }
    }

    companion object {
        @JvmStatic
        fun channelUrl(artist: ChannelInfoItem): String {
            val id = artist.uploaderId
            return if (id != null && id.matches(Regex("UC[a-zA-Z0-9_-]{22}"))) {
                ServiceList.YouTube.channelLHFactory.getUrl("channel/$id")
            } else {
                artist.url
            }
        }

        private fun releasesTab(info: ChannelInfo) = info.tabs.firstOrNull {
            it.contentFilters.firstOrNull()?.name == ChannelTabs.ALBUMS
        }

        /** Direct links to album-only Topic pages also get Music controls. */
        @JvmStatic
        fun isArtistChannel(info: ChannelInfo): Boolean =
            info.serviceId == ServiceList.YouTube.serviceId && info.name.endsWith(" - Topic") &&
                (releasesTab(info) != null || info.featuredItems.any {
                    it is PlaylistInfoItem && it.url.contains("list=OLAK5uy_")
                })
    }
}
