package org.schabi.newpipe.player.music

import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.QueueRecommendations
import org.schabi.newpipe.util.ExtractorHelper
import java.util.Locale
import java.util.concurrent.TimeUnit

internal object MusicRecommendations {
    private const val MAX_ARTISTS = 5
    private const val MAX_SONGS_PER_ARTIST = 25

    fun artistName(name: String?) = name.orEmpty().trim().removeSuffix(" - Topic").trim()

    fun artistsForBatch(currentArtist: String, otherItems: List<PlayerMediaItem>): List<String> =
        (sequenceOf(currentArtist) + otherItems.asSequence()
            .filter { it.serviceId == ServiceList.YouTube.serviceId }
            .map { artistName(it.uploader) })
            .filter(String::isNotEmpty)
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(MAX_ARTISTS)
            .toList()

    fun searchSongs(artist: String): Single<List<StreamInfoItem>> {
        if (artist.isBlank()) return Single.just(emptyList())
        return Single.defer {
            ExtractorHelper.searchFor(
                ServiceList.YouTube.serviceId, artist, listOf(MusicMode.filter(MusicMode.SONGS)),
                emptyList(),
            )
        }.subscribeOn(Schedulers.io())
            .timeout(8, TimeUnit.SECONDS)
            .map { result ->
                matchingSongs(artist, result.relatedItems.filterIsInstance<StreamInfoItem>())
                    .take(MAX_SONGS_PER_ARTIST)
                    .toList()
            }
    }

    @JvmStatic
    fun songsForPanel(artist: String, currentUrl: String): Single<List<StreamInfoItem>> =
        searchSongs(artist).map { songs ->
            val current = MusicMode.canonicalUrl(currentUrl)
            songs.distinctBy { MusicMode.canonicalUrl(it.url) }
                .filter { MusicMode.canonicalUrl(it.url) != current }
        }

    /** Select the first unqueued track from the artist's YouTube Music Songs results. */
    fun nextTrack(
        artist: String,
        tracks: List<StreamInfoItem>,
        queued: List<PlayerMediaItem>,
    ): StreamInfoItem? = QueueRecommendations.nextAutomatic(matchingSongs(artist, tracks), queued)

    private fun matchingSongs(artist: String, tracks: List<StreamInfoItem>): Sequence<StreamInfoItem> {
        val artistKey = artistName(artist).lowercase(Locale.ROOT)
        if (artistKey.isBlank()) return emptySequence()
        return tracks.asSequence().filter { track ->
            track.serviceId == ServiceList.YouTube.serviceId &&
                artistName(track.uploaderName).lowercase(Locale.ROOT) == artistKey &&
                (track.streamType == StreamType.VIDEO_STREAM ||
                    track.streamType == StreamType.AUDIO_STREAM)
        }
    }
}
