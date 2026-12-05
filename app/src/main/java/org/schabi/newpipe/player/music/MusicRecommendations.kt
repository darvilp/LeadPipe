package org.schabi.newpipe.player.music

import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.QueueRecommendations
import java.util.Locale

internal object MusicRecommendations {
    fun artistName(name: String?) = name.orEmpty().trim().removeSuffix(" - Topic").trim()

    /** Select the first unqueued track from the artist's YouTube Music Songs results. */
    fun nextTrack(
        artist: String,
        tracks: List<StreamInfoItem>,
        queued: List<PlayerMediaItem>,
    ): StreamInfoItem? {
        val artistKey = artistName(artist).lowercase(Locale.ROOT)
        if (artistKey.isBlank()) return null
        val songs = tracks.asSequence().filter { track ->
            track.serviceId == ServiceList.YouTube.serviceId &&
                artistName(track.uploaderName).lowercase(Locale.ROOT) == artistKey &&
                (track.streamType == StreamType.VIDEO_STREAM ||
                    track.streamType == StreamType.AUDIO_STREAM)
        }
        return QueueRecommendations.nextAutomatic(songs, queued)
    }
}
