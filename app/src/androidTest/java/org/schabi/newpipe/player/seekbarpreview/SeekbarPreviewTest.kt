package org.schabi.newpipe.player.seekbarpreview

import android.graphics.Bitmap
import android.graphics.Color
import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.stream.Frameset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SeekbarPreviewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val draws = LinkedBlockingQueue<Bitmap>()
    private lateinit var view: ImageView

    private fun page(color: Int): Bitmap = Bitmap.createBitmap(128, 32, Bitmap.Config.ARGB_8888).apply {
        eraseColor(color)
        setPixel(64, 0, Color.MAGENTA)
    }

    private fun nextDraw() = checkNotNull(draws.poll(15, TimeUnit.SECONDS))

    private fun init(block: () -> Unit) = instrumentation.runOnMainSync {
        view = object : ImageView(instrumentation.targetContext) {
            override fun setImageBitmap(bitmap: Bitmap?) {
                super.setImageBitmap(bitmap)
                if (bitmap != null) draws.add(bitmap)
            }
        }
        block()
    }

    @Test
    fun longStoryboardLoadsOnDemandAndEvictsByBytes() {
        val calls = LinkedBlockingQueue<String>()
        val holder = SeekbarPreviewThumbnailHolder(128 * 32 * 4) {
            calls.add(it)
            page(Color.BLUE)
        }
        init {
            holder.reset(Frameset(List(1_000) { "$it" }, 64, 32, 2_000, 1_000, 2, 1))
            holder.showAt(500, 256, view)
        }
        val original = nextDraw()
        assertEquals(Color.BLUE, original.getPixel(0, 0))
        instrumentation.runOnMainSync {
            repeat(300) { holder.showAt(it, 256, view) }
            holder.showAt(501, 256, view)
            holder.showAt(501, 384, view)
        }
        assertEquals(Color.MAGENTA, nextDraw().getPixel(0, 0))
        assertEquals(96, nextDraw().width)
        assertTrue(draws.isEmpty())
        instrumentation.runOnMainSync { holder.showAt(Int.MAX_VALUE, 256, view) }
        nextDraw()
        instrumentation.runOnMainSync { holder.showAt(0, 256, view) }
        nextDraw()
        assertEquals(listOf("0", "999", "0"), calls.toList())
        assertFalse(original.isRecycled)
    }

    @Test
    fun onlyTheLatestFrameIsPaintedAndDisplayedPageIsNeverRecycled() {
        val gate = CountDownLatch(1)
        val immutablePage = page(Color.GREEN).copy(Bitmap.Config.ARGB_8888, false)!!
        val holder = SeekbarPreviewThumbnailHolder(immutablePage.allocationByteCount) {
            gate.await(10, TimeUnit.SECONDS)
            if (it == "a") page(Color.RED) else immutablePage
        }
        init {
            holder.reset(Frameset(listOf("a", "b"), 128, 32, 2, 1_000, 1, 1))
            holder.showAt(0, 512, view)
            holder.showAt(1_000, 512, view)
        }
        gate.countDown()
        val drawn = nextDraw()
        assertEquals(Color.GREEN, drawn.getPixel(0, 0))
        instrumentation.runOnMainSync {
            holder.reset(Frameset(listOf("next"), 128, 32, 1, 1_000, 1, 1))
            holder.showAt(0, 512, view)
        }
        assertEquals(Color.GREEN, nextDraw().getPixel(0, 0))
        assertFalse(immutablePage.isRecycled)
        assertFalse(drawn.isRecycled)
    }
}
