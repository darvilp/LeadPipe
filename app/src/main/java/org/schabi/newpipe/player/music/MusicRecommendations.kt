package org.schabi.newpipe.player.music

import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.Locale

internal object MusicRecommendations {
    fun artistName(name: String?) = name.orEmpty().trim().removeSuffix(" - Topic").trim()

    /** Select the first unqueued track from the artist's YouTube Music Songs results. */
    fun nextTrack(
        artist: String,
        tracks: List<StreamInfoItem>,
        queuedUrls: List<String>,
    ): StreamInfoItem? {
        val artistKey = artistName(artist).lowercase(Locale.ROOT)
        if (artistKey.isBlank()) return null
        val queued = queuedUrls.mapTo(HashSet(), MusicMode::canonicalUrl)
        return tracks.firstOrNull { track ->
            track.serviceId == ServiceList.YouTube.serviceId &&
                (track.streamType == StreamType.VIDEO_STREAM || track.streamType == StreamType.AUDIO_STREAM) &&
                artistName(track.uploaderName).lowercase(Locale.ROOT) == artistKey &&
                MusicMode.canonicalUrl(track.url) !in queued
        }
    }
}
