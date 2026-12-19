package org.schabi.newpipe.player.resolver

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.player.PlayerService.PlayerType
import org.schabi.newpipe.player.helper.PlayerDataSource
import org.schabi.newpipe.player.mediaitem.ExoMediaItems
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver.SourceType

@RunWith(AndroidJUnit4::class)
class SourceContinuityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resolver = SourceResolver(
        context,
        PlayerDataSource(context, "test", DefaultBandwidthMeter.Builder(context).build()),
        PlayerQualityResolver(context) { true }
    )
    private val combined = VideoStream.Builder().setId("mp4")
        .setContent("file:///combined.mp4", true).setMediaFormat(MediaFormat.MPEG_4)
        .setResolution("360p").setIsVideoOnly(false).build()
    // No SABR session metadata. Trying to initialize this unused option would fail.
    private val sabr = VideoStream.Builder().setId("sabr")
        .setContent("sabr://unused", true).setDeliveryMethod(DeliveryMethod.SABR)
        .setMediaFormat(MediaFormat.MPEG_4).setResolution("144p").setIsVideoOnly(false).build()

    private fun fixture(vararg videos: VideoStream) = StreamInfo(
        ServiceList.YouTube.serviceId, "fixture", "https://example.invalid/fixture", "Fixture"
    ).apply {
        streamType = StreamType.VIDEO_STREAM
        duration = 30
        videoStreams = videos.toList()
        audioStreams = listOf(AudioStream.Builder().setId("audio")
            .setContent("file:///audio.m4a", true).setMediaFormat(MediaFormat.M4A)
            .setAverageBitrate(96).build())
    }

    @Test
    fun hiddenMainAndPopupKeepQualityWhenThePlaylistAdvances() {
        resolver.setSelectedStream(combined)
        for (type in listOf(PlayerType.VIDEO, PlayerType.POPUP)) {
            for (info in listOf(fixture(combined), fixture(combined, sabr))) {
                val source = requireNotNull(resolver.resolve(type, true, info, 0, 0))
                val tag = ExoMediaItems.fromMediaItem(source.mediaItem).get()
                assertEquals(combined, tag.maybeQuality.get().selectedVideoStream)
                assertEquals("file:///combined.mp4", source.mediaItem.localConfiguration!!.uri.toString())
            }
        }
    }

    @Test
    fun explicitBackgroundUsesAudioWithoutOpeningUnusedSabrVideo() {
        val info = fixture(sabr)
        val source = requireNotNull(resolver.resolve(PlayerType.AUDIO, true, info, 7000, 0))
        assertEquals("file:///audio.m4a", source.mediaItem.localConfiguration!!.uri.toString())
        assertFalse(ExoMediaItems.fromMediaItem(source.mediaItem).get().maybeQuality.isPresent)
        assertEquals(SourceType.VIDEO_WITH_AUDIO_OR_AUDIO_ONLY, resolver.getStreamSourceType().get())
        assertThrows(IllegalStateException::class.java) {
            resolver.resolve(PlayerType.VIDEO, true, info, 7000, 0)
        }
    }

    @Test
    fun backgroundCanStillUseCombinedFileWhenThereIsNoAudioAlternative() {
        val info = fixture(combined).apply { audioStreams = emptyList() }
        val source = requireNotNull(resolver.resolve(PlayerType.AUDIO, true, info, 0, 0))
        assertTrue(ExoMediaItems.fromMediaItem(source.mediaItem).get().maybeQuality.isPresent)
        assertEquals("file:///combined.mp4", source.mediaItem.localConfiguration!!.uri.toString())
    }
}
