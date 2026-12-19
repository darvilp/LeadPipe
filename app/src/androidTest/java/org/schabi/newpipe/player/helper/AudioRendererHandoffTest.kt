package org.schabi.newpipe.player.helper

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.exoplayer2.Format
import com.google.android.exoplayer2.Renderer
import com.google.android.exoplayer2.RendererConfiguration
import com.google.android.exoplayer2.analytics.PlayerId
import com.google.android.exoplayer2.audio.AudioRendererEventListener
import com.google.android.exoplayer2.audio.AudioSink
import com.google.android.exoplayer2.audio.MediaCodecAudioRenderer
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector
import com.google.android.exoplayer2.source.EmptySampleStream
import com.google.android.exoplayer2.video.VideoRendererEventListener
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import java.nio.ByteBuffer

@RunWith(AndroidJUnit4::class)
class AudioRendererHandoffTest {
    @Test
    fun dropsPreRollWithStandardVideoRenderer() = checkHandoff(false)

    @Test
    fun dropsPreRollWithSurfaceWorkaround() = checkHandoff(true)

    private fun checkHandoff(workaround: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val factory = CustomRenderersFactory(context, workaround)
        val output = mutableListOf<Long>()
        val sink = Proxy.newProxyInstance(
            AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)
        ) { _, method, args ->
            if (method.name == "handleBuffer") output.add(args!![1] as Long) else null
        } as AudioSink
        val renderers = ArrayList<Renderer>()
        val handler = Handler(Looper.getMainLooper())
        factory.buildVideoRenderers(context, 0, MediaCodecSelector.DEFAULT, true, handler,
            object : VideoRendererEventListener {}, 5000L, renderers)
        assertEquals(workaround, renderers.single() is CustomMediaCodecVideoRenderer)
        renderers.clear()
        factory.buildAudioRenderers(context, 0, MediaCodecSelector.DEFAULT, true, sink, handler,
            object : AudioRendererEventListener {}, renderers)
        val audio = renderers.single() as MediaCodecAudioRenderer
        audio.init(0, PlayerId.UNSET)
        val format = Format.Builder().setSampleMimeType("audio/raw")
            .setSampleRate(48000).setChannelCount(2).build()
        audio.enable(RendererConfiguration.DEFAULT, arrayOf(format), EmptySampleStream(),
            5_000_000L, false, false, 0L, 0L)
        try {
            // Feed decoded buffers into ExoPlayer without relying on a particular hardware codec.
            val process = audio.javaClass.declaredMethods.single { it.name == "processOutputBuffer" }
            process.isAccessible = true
            fun send(timestampUs: Long, decodeOnly: Boolean = false) {
                assertEquals(true, process.invoke(audio, 0L, 0L, null, ByteBuffer.allocateDirect(16),
                    0, 0, 1, timestampUs, decodeOnly, false, format))
            }
            send(1_000_000)
            send(4_999_999)
            send(5_000_000)
            send(5_010_000, decodeOnly = true)
            send(5_020_000)
            audio.resetPosition(1_000_000)
            send(999_999)
            send(1_000_000)
            assertEquals(listOf(5_000_000L, 5_020_000L, 1_000_000L), output)
        } finally {
            audio.disable()
        }
    }
}
