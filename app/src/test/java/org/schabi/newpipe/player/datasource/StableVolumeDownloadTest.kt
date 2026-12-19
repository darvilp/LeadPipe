package org.schabi.newpipe.player.datasource

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.services.youtube.sabr.YoutubeSabrInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.util.AudioStreamDrcFilter
import org.schabi.newpipe.util.SecondaryStreamHelper
import us.shandian.giga.get.MissionRecoveryInfo
import us.shandian.giga.get.SabrDownloadFormatResolver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

class StableVolumeDownloadTest {
    private fun audio(track: String?, drc: Boolean) = AudioStream.Builder()
        .setId("140").setContent("https://example.invalid/audio", true)
        .setMediaFormat(MediaFormat.M4A).setItagItem(ItagItem.getItag(140))
        .setAverageBitrate(128).setAudioTrackId(track).setIsDrc(drc)
        .setDeliveryMethod(DeliveryMethod.SABR).build()

    private fun format(track: String, drc: Boolean) = YoutubeSabrInfo.Format.fromParsedFormat(
        ItagItem.getItag(140), 123L, track, "audio/mp4", track, track, drc, null, 0, 0
    )

    @Test
    fun standardIsDefaultAndOnlyMatchingAlternateIsOffered() {
        val stable = audio(null, true)
        val standard = audio(null, false)
        val spanish = audio("es.1", false)
        val tracks = listOf(stable, spanish, standard)
        val video = VideoStream.Builder().setId("137").setContent("file:///test", true)
            .setResolution("1080p").setMediaFormat(MediaFormat.MPEG_4).setIsVideoOnly(true).build()
        assertSame(standard, SecondaryStreamHelper.getAudioStreamFor(null, tracks, video))
        assertSame(stable, AudioStreamDrcFilter.downloadVariant(tracks, standard, true))
        assertSame(spanish, AudioStreamDrcFilter.downloadVariant(tracks, spanish, true))
        assertEquals(listOf(spanish, standard), AudioStreamDrcFilter.filter(tracks, false))
        assertEquals(listOf(stable, spanish), AudioStreamDrcFilter.filter(tracks, true))
        assertSame(stable, AudioStreamDrcFilter.filter(listOf(stable), false).single())
    }

    @Test
    fun resumedDownloadsRequireTheChosenVariantAndLanguage() {
        val normal = format("en.0", false)
        val stable = format("en.0", true)
        val dub = format("es.1", true)
        fun info(vararg formats: YoutubeSabrInfo.Format) = YoutubeSabrInfo(
            "id", "cpn", "version", null, "https://example.invalid", null, formats.toList()
        )
        for (enabled in listOf(false, true)) {
            val bytes = ByteArrayOutputStream()
            ObjectOutputStream(bytes).use { it.writeObject(MissionRecoveryInfo(audio("en.0", enabled))) }
            val restored = ObjectInputStream(ByteArrayInputStream(bytes.toByteArray())).use {
                it.readObject() as MissionRecoveryInfo
            }
            val expected = if (enabled) stable else normal
            val other = if (enabled) normal else stable
            assertSame(expected, SabrDownloadFormatResolver.selectedAudioFormat(
                info(dub, other, expected), arrayOf(restored)
            ))
            assertThrows(IOException::class.java) {
                SabrDownloadFormatResolver.selectedAudioFormat(info(other, dub), arrayOf(restored))
            }
        }
    }

    @Test
    fun matchingSegmentNumbersAndItagsDoNotShareCachedBytes() {
        val standard = SabrSegmentKey.media(format("en.0", false), 4)
        val stable = SabrSegmentKey.media(format("en.0", true), 4)
        assertNotEquals(standard, stable)
        assertNotEquals(standard.getCacheKey("id"), stable.getCacheKey("id"))
        assertFalse(standard.getCacheKey("id").contains("drc"))
    }
}
