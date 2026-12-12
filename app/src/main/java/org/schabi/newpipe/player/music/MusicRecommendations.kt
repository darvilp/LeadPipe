package org.schabi.newpipe.player.music

import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.util.ExtractorHelper
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object MusicRecommendations {
    private const val MAX_ARTISTS = 5
    private const val MAX_SONGS_PER_SEARCH = 25

    @JvmStatic
    fun artistName(name: String?): String = YoutubeParsingHelper
        .normalizeYoutubeChannelName(name.orEmpty().trim()).removeSuffix(" - Topic").trim()

    fun artistsForBatch(currentArtist: String, otherItems: List<PlayerMediaItem>): List<String> =
        (sequenceOf(currentArtist) + otherItems.asSequence()
            .filter { it.serviceId == ServiceList.YouTube.serviceId }
            .map { artistName(it.uploader) })
            .filter(String::isNotEmpty)
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(MAX_ARTISTS)
            .toList()

    fun searchSongs(query: String): Single<List<StreamInfoItem>> {
        if (query.isBlank()) return Single.just(emptyList())
        return Single.defer {
            ExtractorHelper.searchFor(
                ServiceList.YouTube.serviceId, query, listOf(MusicMode.filter(MusicMode.SONGS)),
                emptyList(),
            )
        }.subscribeOn(Schedulers.io())
            .timeout(8, TimeUnit.SECONDS)
            .map { result -> songsFromSearch(result.relatedItems) }
    }

    @JvmStatic
    fun songsForPanel(artist: String, currentUrl: String): Single<List<StreamInfoItem>> =
        searchSongs(artist).map { songs ->
            val current = MusicMode.canonicalUrl(currentUrl)
            songs.distinctBy { MusicMode.canonicalUrl(it.url) }
                .filter { MusicMode.canonicalUrl(it.url) != current }
        }

    /** Keep playable tracks in the order returned by YouTube Music's Songs filter. */
    fun songsFromSearch(items: List<InfoItem>): List<StreamInfoItem> =
        playableSongs(items).take(MAX_SONGS_PER_SEARCH).toList()

    @JvmStatic
    fun songsFromArtist(
        items: List<InfoItem>,
        name: String,
        artistId: String?,
    ): List<StreamInfoItem> {
        val artist = artistName(name)
        return playableSongs(items)
            .filter { track ->
                val uploaderId = track.uploaderId
                if (!artistId.isNullOrBlank() && !uploaderId.isNullOrBlank()) {
                    artistId == uploaderId
                } else {
                    artist.isNotEmpty() && artistName(track.uploaderName).equals(artist, ignoreCase = true)
                }
            }
            .distinctBy { MusicMode.canonicalUrl(it.url) }
            .take(MAX_SONGS_PER_SEARCH)
            .toList()
    }

    private fun playableSongs(items: List<InfoItem>): Sequence<StreamInfoItem> =
        items.asSequence()
            .filterIsInstance<StreamInfoItem>()
            .filter { track ->
                track.serviceId == ServiceList.YouTube.serviceId &&
                    (track.streamType == StreamType.VIDEO_STREAM ||
                        track.streamType == StreamType.AUDIO_STREAM)
            }
}
