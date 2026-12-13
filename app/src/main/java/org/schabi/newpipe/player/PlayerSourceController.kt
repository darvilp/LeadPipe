package org.schabi.newpipe.player

import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.trackselection.MappingTrackSelector
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver.SourceType

/**
 * Owns the audio/video source switching: minimizing a video player to audio-only (background or
 * end screen) and back, the decision whether the [org.schabi.newpipe.player.playback.MediaSourceManager]
 * must be reloaded for the new source, the SABR delivery detection and the video renderer index
 * lookup on the track selector.
 *
 * [Player] keeps only the [Player.isAudioOnly] flag itself, because [Player.sourceOf] reads it
 * when building the next media source.
 */
class PlayerSourceController(private val player: Player) {

    var sourceSwitchRecoveryItem: PlayerMediaItem? = null

    var isMainPlayerDetailsBrowsing = false

    /** Keep the active main queue playing as audio while another detail page is shown. */
    fun setDetailsBrowsing(browsing: Boolean) {
        isMainPlayerDetailsBrowsing = browsing
        if (player.videoPlayerSelected()) {
            useVideoSource(!browsing)
        }
    }

    /** Handle automatic visibility changes separately from explicit player switches. */
    @JvmOverloads
    fun useVideoSource(videoEnabled: Boolean, modeSwitch: Boolean = false) {
        val playQueue = player.playQueue ?: return
        val metadata = player.currentMetadata
        val sourceVideo = metadata?.maybeQuality?.orElse(null)?.selectedVideoStream
        // An explicit Background switch must still select audio after pressing Home.
        val switchingFromHiddenVideo = modeSwitch && !videoEnabled && keepingVideoTracks()
        if ((player.isAudioOnly == !videoEnabled && !switchingFromHiddenVideo)
            || (player.audioPlayerSelected() && videoEnabled)) return

        val keepLiveEdge = modeSwitch && player.isLiveEdge
        player.setRecovery()
        player.setAudioOnly(!videoEnabled)
        if (!player.isAudioOnly && !player.isControlsVisible) player.hideSystemUIIfNeeded()

        val info = if (player.currentItem == playQueue.item) {
            player.currentStreamInfo.orElse(null)
        } else null
        val sourceType = player.sourceResolver.getStreamSourceType().orElse(
            SourceType.VIDEO_WITH_AUDIO_OR_AUDIO_ONLY)
        val sabrVideoSource = sourceVideo?.deliveryMethod == DeliveryMethod.SABR
        // Check the playing queue slot. Metadata can lag behind a skip and the resolver
        // may already be working on a different song.
        val keepMusicVideo = playQueue.isMusicMode && player.videoPlayerSelected()
            && !modeSwitch && sourceSwitchRecoveryItem == null
            && info?.streamType == StreamType.VIDEO_STREAM && sourceVideo != null
            && metadata == playQueue.item
            && playQueue.index == player.simpleExoPlayer.currentMediaItemIndex
        // Browsing other details detaches the video surface just like leaving the app.
        // On a combined MP4, reselecting video can seek the shared sample queue and
        // reset audio. Let SurfaceHolderCallback detach the display instead. The next
        // song still resolves in audio-only mode while hidden.
        if (keepMusicVideo && !videoEnabled && !sourceVideo.isVideoOnly()
            && sourceVideo.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP) {
            return
        }
        // An audio-origin SABR source lacks video quality and subtitle sources.
        val needsVideoSource = videoEnabled && sourceVideo == null
            && sourceType != SourceType.LIVE_STREAM && info?.hasVideo() == true
        val reload = info == null || needsVideoSource || (!sabrVideoSource && !keepMusicVideo
            && playQueueManagerReloadingNeeded(sourceType, info, getVideoRendererIndex()))
        setVideoTracksEnabled(videoEnabled)
        if (reload && !player.isLiveIdle) {
            if (playQueue.index == player.simpleExoPlayer.currentMediaItemIndex
                && (player.currentItem == null || player.currentItem == playQueue.item)) {
                sourceSwitchRecoveryItem = playQueue.item
                if (keepLiveEdge) playQueue.unsetRecovery(playQueue.index)
            }
            player.reloadPlayQueueManager()
        }
    }

    private fun keepingVideoTracks() = player.isAudioOnly &&
        C.TRACK_TYPE_VIDEO !in player.trackSelector.parameters.disabledTrackTypes

    fun onQueueItemChanged() {
        if (keepingVideoTracks()) setVideoTracksEnabled(false)
    }

    private fun setVideoTracksEnabled(enabled: Boolean) {
        player.trackSelector.setParameters(player.trackSelector.buildUponParameters()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled))
    }

    // A song preloaded by the audio resolver while minimized needs a picture again on
    // return. A video resolver tag always carries quality, even if no video was playable.
    fun needsVideoForPreload(tag: PlayerMediaItem): Boolean =
        player.videoPlayerSelected() && !player.isAudioOnly && player.playQueue?.isMusicMode == true
            && tag.streamType == StreamType.VIDEO_STREAM && !tag.maybeQuality.isPresent
            && tag.maybeStreamInfo.orElse(null)?.hasVideo() == true

    private fun StreamInfo.hasVideo() =
        !videoStreams.isNullOrEmpty() || !videoOnlyStreams.isNullOrEmpty()

    // SABR can keep the selected quality while its video track is disabled. Only
    // do this when a fallback to a combined file cannot consume video data.
    fun keepSabrVideo(info: StreamInfo): Boolean =
        player.videoPlayerSelected() && player.playQueue?.isMusicMode == true
            && info.streamType == StreamType.VIDEO_STREAM && info.hasVideo()
            && info.videoStreams.orEmpty().all { it.deliveryMethod == DeliveryMethod.SABR }
            && info.videoOnlyStreams.orEmpty().all { it.deliveryMethod == DeliveryMethod.SABR }

    /**
     * Return whether the play queue manager needs to be reloaded when switching player type.
     *
     *
     * The play queue manager needs to be reloaded if the video renderer index is not known and if
     * the content is not an audio content, but also if none of the following cases is met:
     *
     *  * the content is an [StreamType.AUDIO_STREAM] audio stream or an
     *  [StreamType.AUDIO_LIVE_STREAM] audio live stream;
     *  * the content is a [StreamType.LIVE_STREAM] live stream and the source type is a
     *  [SourceType.LIVE_STREAM] live source;
     *  * the content's source is [SourceType.VIDEO_WITH_SEPARATED_AUDIO] a video stream
     *  with a separated audio source or has no audio-only streams available **and** is a
     *  [StreamType.LIVE_STREAM] live stream or a
     *  [StreamType.LIVE_STREAM] live stream.
     *
     *
     * @param sourceType         the [SourceType] of the stream
     * @param streamInfo         the [org.schabi.newpipe.extractor.stream.StreamInfo] of the stream
     * @param videoRendererIndex the video renderer index of the video source, if that's a video
     * source (or [.RENDERER_UNAVAILABLE])
     * @return whether the play queue manager needs to be reloaded
     */
    private fun playQueueManagerReloadingNeeded(
        sourceType: SourceType,
        streamInfo: StreamInfo,
        videoRendererIndex: Int,
    ): Boolean {
        val streamType = streamInfo.streamType

        if (videoRendererIndex == Player.RENDERER_UNAVAILABLE && streamType
            != StreamType.AUDIO_STREAM && streamType != StreamType.AUDIO_LIVE_STREAM
        ) {
            return true
        }

        // The content is an audio stream, an audio live stream, or a live stream with a live
        // source: it's not needed to reload the play queue manager because the stream source will
        // be the same as the current played
        if (streamType == StreamType.AUDIO_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM
            || streamType == StreamType.LIVE_STREAM && sourceType == SourceType.LIVE_STREAM
        ) {
            return false
        }

        // The content's source is a video with separated audio or a video with audio -> the video
        // and its fetch may be disabled
        // The content's source is a video with embedded audio and the content has no separated
        // audio stream available: it's probably not needed to reload the play queue manager
        // because the stream source will be probably the same as the current played
        if (sourceType == SourceType.VIDEO_WITH_SEPARATED_AUDIO
            || sourceType == SourceType.VIDEO_WITH_AUDIO_OR_AUDIO_ONLY
            && streamInfo.audioStreams.isNullOrEmpty()
        ) {
            // It's not needed to reload the play queue manager only if the content's stream type
            // is a video stream or a live stream
            return streamType != StreamType.VIDEO_STREAM && streamType != StreamType.LIVE_STREAM
        }

        // Other cases: the play queue manager reload is needed
        return true
    }

    fun isCurrentStreamSabr(): Boolean {
        return player.currentStreamInfo.map { info ->
            info.videoOnlyStreams.any { it.deliveryMethod == DeliveryMethod.SABR }
                    || info.videoStreams.any { it.deliveryMethod == DeliveryMethod.SABR }
                    || info.audioStreams.any { it.deliveryMethod == DeliveryMethod.SABR }
        }.orElse(false)
    }

    /**
     * Get the video renderer index of the current playing stream.
     *
     * This method returns the video renderer index of the current
     * [MappingTrackSelector.MappedTrackInfo] or [Player.RENDERER_UNAVAILABLE] if the current
     * [MappingTrackSelector.MappedTrackInfo] is null or if there is no video renderer index.
     *
     * @return the video renderer index or [Player.RENDERER_UNAVAILABLE] if it cannot be get
     */
    private fun getVideoRendererIndex(): Int {
        val mappedTrackInfo = player.trackSelector.currentMappedTrackInfo
            ?: return Player.RENDERER_UNAVAILABLE

        // Check every renderer
        for (i in 0 until mappedTrackInfo.rendererCount) {
            // Check the renderer is a video renderer and has at least one track
            if (!mappedTrackInfo.getTrackGroups(i).isEmpty
                && player.simpleExoPlayer.getRendererType(i) == C.TRACK_TYPE_VIDEO
            ) {
                // Return the first index found (there is at most one renderer per renderer type)
                return i
            }
        }
        // No video renderer index with at least one track found: return unavailable index
        return Player.RENDERER_UNAVAILABLE
    }
}
