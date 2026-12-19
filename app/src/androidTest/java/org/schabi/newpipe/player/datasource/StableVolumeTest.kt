package org.schabi.newpipe.player.datasource

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.services.youtube.sabr.YoutubeSabrInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerService.PlayerType
import org.schabi.newpipe.player.helper.PlayerDataSource
import org.schabi.newpipe.player.resolver.PlayerQualityResolver
import org.schabi.newpipe.player.resolver.SourceResolver
import org.schabi.newpipe.util.AudioStreamSelector

@RunWith(AndroidJUnit4::class)
class StableVolumeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    private val music = context.getString(R.string.youtube_drc_music_key)
    private val video = context.getString(R.string.youtube_drc_video_key)
    private val language = context.getString(R.string.preferred_audio_language_key)
    private val previous = prefs.all.filterKeys { it in setOf(music, video, language) }

    @Before
    fun clearPreferences() {
        prefs.edit().remove(music).remove(video).putString(language, "original").apply()
    }

    @After
    fun restorePreferences() {
        val editor = prefs.edit().remove(music).remove(video).remove(language)
        previous.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
            }
        }
        editor.apply()
    }

    private fun audio(id: String, track: String, drc: Boolean, sabr: YoutubeSabrInfo? = null) =
        AudioStream.Builder().setId(id).setContent("file:///$id.m4a", true)
            .setMediaFormat(MediaFormat.M4A).setAverageBitrate(128).setAudioTrackId(track)
            .setAudioTrackName(if (track == "en.0") "English (original)" else "Spanish")
            .setIsDrc(drc).apply {
                if (sabr != null) {
                    setItagItem(ItagItem.getItag(140))
                    setDeliveryMethod(DeliveryMethod.SABR)
                    setDeliveryMethodInfo(sabr)
                }
            }.build()

    @Test
    fun queuePreferencesAreIndependentAndOnlyAffectNewSources() {
        val info = StreamInfo(ServiceList.YouTube.serviceId, "id", "https://example.invalid", "Test")
        info.streamType = StreamType.VIDEO_STREAM
        info.duration = 30
        info.audioStreams = listOf(
            audio("stable", "en.0", true), audio("normal", "en.0", false), audio("dub", "es.1", false)
        )
        val resolver = SourceResolver(
            context, PlayerDataSource(context, "test", DefaultBandwidthMeter.Builder(context).build()),
            PlayerQualityResolver(context) { true }
        )
        fun resolve(isMusic: Boolean, type: PlayerType = PlayerType.AUDIO) =
            requireNotNull(resolver.resolve(type, type == PlayerType.AUDIO, info, 0, 0, isMusic))
                .mediaItem.localConfiguration!!

        val buffered = resolve(true)
        assertEquals("normal.m4a", buffered.uri.lastPathSegment)
        assertEquals("normal.m4a", resolve(false).uri.lastPathSegment)
        prefs.edit().putBoolean(music, true).apply()
        assertEquals("stable.m4a", resolve(true).uri.lastPathSegment)
        assertEquals("normal.m4a", resolve(false).uri.lastPathSegment)
        assertEquals("normal.m4a", buffered.uri.lastPathSegment)
        assertEquals(1, AudioStreamSelector.getDefaultAudioFormat(context, info.audioStreams))

        prefs.edit().putBoolean(music, false).putBoolean(video, true).putString(language, "fr").apply()
        assertEquals("normal.m4a", resolve(true).uri.lastPathSegment)
        assertEquals("stable.m4a", resolve(false, PlayerType.VIDEO).uri.lastPathSegment)
        assertEquals("stable.m4a", resolve(false).uri.lastPathSegment)
        resolver.setAudioTrack("es.1")
        assertEquals("dub.m4a", resolve(false).uri.lastPathSegment)
        assertEquals(3, info.audioStreams.size)
    }

    @Test
    fun sabrBootstrapAndAdaptiveFormatsAgreeAndKeepOtherLanguages() {
        fun format(track: String?, drc: Boolean) = YoutubeSabrInfo.Format.fromParsedFormat(
            ItagItem.getItag(if (track == null) 137 else 140), 123L, track,
            if (track == null) "video/mp4" else "audio/mp4", track, track, drc, null, 0, 0
        )
        val normal = format("en.0", false)
        val stable = format("en.0", true)
        val spanish = format("es.1", false)
        val info = YoutubeSabrInfo("id", "cpn", "version", null, "https://example.invalid",
            null, listOf(stable, normal, spanish, format(null, false)))
        val streams = listOf(
            audio("normal", "en.0", false, info), audio("stable", "en.0", true, info),
            audio("dub", "es.1", false, info)
        )
        for (enabled in listOf(true, false)) {
            val source = SabrSessionHelper.createSourceSpec("id", 137, streams, info, enabled)
            val expected = if (enabled) stable else normal
            assertSame(expected, source.bootstrapAudioFormat)
            assertEquals(listOf(expected, spanish), source.audioFormats)
        }
        prefs.edit().putString(language, "es").apply()
        val dub = SabrSessionHelper.createSourceSpec("id", 137, streams, info, true)
        assertSame(spanish, dub.bootstrapAudioFormat)
        assertFalse(dub.audioFormats.contains(normal))
    }
}
