package org.schabi.newpipe.player.music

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

/** Build a Music queue exclusively from the selected artist's channel. */
internal class ArtistAlbums(private val channel: ChannelInfo) {
    val releases = releasesTab(channel)
    val featured = albums(channel.featuredItems, fromReleases = false)
    val tracks = MusicRecommendations.songsFromArtist(
        channel.relatedItems.orEmpty(), channel.name, channel.id,
    )

    val canPlay get() = releases != null || featured.isNotEmpty() || tracks.isNotEmpty()
    val canShuffleAlbums get() = releases != null || featured.size > 1

    val hasAlbums get() = releases != null || featured.isNotEmpty()

    /** Preserve interleaving of standalone tracks and releases on Home-only Topic pages. */
    fun page(): List<InfoItem> {
        val accepted = (featured + tracks).toMutableSet()
        return channel.featuredItems.filter { accepted.remove(it) }.ifEmpty { tracks }
    }

    fun releases(items: List<InfoItem>) = albums(items, fromReleases = true)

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
        // The extractor reports the first credited channel on a collaboration.
        // A single credit with a different ID is a namesake, even if the labels match.
        if (credits.equals(artist, ignoreCase = true)) return item.uploaderId.isNullOrBlank()
        return credits.split(", ").any {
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

        /** Direct Topic links also get Music controls for song-only channels. */
        @JvmStatic
        fun isArtistChannel(info: ChannelInfo): Boolean =
            info.serviceId == ServiceList.YouTube.serviceId && YoutubeParsingHelper.normalizeYoutubeChannelName(info.name).endsWith(" - Topic") &&
                (releasesTab(info) != null || info.featuredItems.any {
                    it is PlaylistInfoItem && it.url.contains("list=OLAK5uy_")
                } || MusicRecommendations.songsFromArtist(info.relatedItems.orEmpty(), info.name, info.id).isNotEmpty())
    }
}
