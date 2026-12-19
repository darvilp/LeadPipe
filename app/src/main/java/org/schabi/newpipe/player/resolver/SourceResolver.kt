package org.schabi.newpipe.player.resolver

import android.content.Context
import com.google.android.exoplayer2.source.MediaSource
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.player.PlaybackStartupTrace
import org.schabi.newpipe.player.PlayerService.PlayerType
import org.schabi.newpipe.player.helper.PlayerDataSource
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver.SourceType
import org.schabi.newpipe.util.AudioStreamDrcFilter
import java.util.Optional

/**
 * Owns the audio/video [PlaybackResolver]s and decides which one to use for the current playback
 * mode. This decision used to live in [org.schabi.newpipe.player.Player.sourceOf]; the mutable
 * resolver selection state (selected stream, audio track, last [SourceType]) is now kept here
 * instead of being spread over the player.
 */
class SourceResolver(
    private val context: Context,
    dataSource: PlayerDataSource,
    qualityResolver: QualityResolver,
) {
    private val videoResolver = VideoPlaybackResolver(context, dataSource, qualityResolver)
    private val audioResolver = AudioPlaybackResolver(context, dataSource)

    @JvmOverloads
    fun resolve(
        playerType: PlayerType,
        isAudioOnly: Boolean,
        info: StreamInfo,
        initialPositionMs: Long,
        startupTraceId: Long,
        musicQueue: Boolean = false,
    ): MediaSource? {
        PlaybackStartupTrace.mark(startupTraceId, "resolver_started")

        // Read once per source. Already playing and buffered items retain their audio.
        val stableVolume = AudioStreamDrcFilter.enabled(context, musicQueue)
        // An explicit Background selection takes precedence. Home and browsing only hide
        // the picture. Keep video quality and subtitles available on the next queue item,
        // even when the previous source was a combined file with a separate audio option.
        val resolved = if (playerType == PlayerType.AUDIO ||
            (isAudioOnly && !keepVideoWhileHidden(info))
        ) {
            resolveAudio(info, initialPositionMs, stableVolume)
        } else {
            videoResolver.resolve(info, initialPositionMs, stableVolume)
        }
        PlaybackStartupTrace.mark(startupTraceId, "resolver_finished")
        return resolved
    }

    private fun resolveAudio(
        info: StreamInfo,
        initialPositionMs: Long,
        stableVolume: Boolean,
    ): MediaSource? {
        val audioSource = audioResolver.resolve(info, initialPositionMs, stableVolume)
            ?: return videoResolver.resolve(info, initialPositionMs, stableVolume)
        // Keep source switching metadata current without initializing an unused video source.
        videoResolver.updateStreamSourceType(info, stableVolume)
        return audioSource
    }

    private fun keepVideoWhileHidden(info: StreamInfo): Boolean {
        if (info.streamType == StreamType.VIDEO_STREAM) {
            return info.videoStreams.isNotEmpty() || info.videoOnlyStreams.isNotEmpty()
        }
        // Preserve the existing live and post-live source selection rules.
        val sourceType = videoResolver.streamSourceType.orElse(SourceType.VIDEO_WITH_AUDIO_OR_AUDIO_ONLY)
        return sourceType != SourceType.VIDEO_WITH_AUDIO_OR_AUDIO_ONLY
            || info.videoOnlyStreams.any { it.deliveryMethod == DeliveryMethod.SABR }
            || info.videoStreams.any { it.deliveryMethod == DeliveryMethod.SABR }
    }

    fun setSelectedStream(stream: VideoStream) {
        videoResolver.setSelectedStream(stream)
    }

    fun getAudioTrack(): String? = videoResolver.audioTrack

    fun setAudioTrack(audioTrackId: String?) {
        videoResolver.audioTrack = audioTrackId
        audioResolver.audioTrack = audioTrackId
    }

    fun getStreamSourceType(): Optional<SourceType> = videoResolver.streamSourceType
}
