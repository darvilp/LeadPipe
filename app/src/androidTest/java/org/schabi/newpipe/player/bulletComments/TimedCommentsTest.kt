package org.schabi.newpipe.player.bulletComments

import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.bulletComments.BulletCommentsInfoItem
import org.schabi.newpipe.views.BulletCommentsView
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class TimedCommentsTest {
    private var reads = 0
    private fun item(ms: Long) = object : BulletCommentsInfoItem(0, "", "") {
        init { setDuration(Duration.ofMillis(ms)) }
        override fun getDuration(): Duration {
            reads++
            return super.getDuration()
        }
    }

    @Test
    fun stableTiesExclusiveEndAndSeeking() {
        val first = item(50)
        val second = item(50)
        val zero = item(0)
        val tail = item(500)
        val source = listOf(first, tail, zero, second)
        val comments = TimedComments(source)
        assertSame(first, source.first())
        assertSame(zero, comments.takeUntil(Duration.ofMillis(50)).single())
        assertTrue(comments.takeUntil(Duration.ofMillis(50)).isEmpty())
        val tied = comments.takeUntil(Duration.ofMillis(100))
        assertEquals(2, tied.size)
        assertSame(first, tied[0])
        assertSame(second, tied[1])
        comments.seek(Duration.ofMillis(500))
        assertSame(tail, comments.takeUntil(Duration.ofSeconds(Long.MAX_VALUE)).single())
        assertTrue(comments.takeUntil(Duration.ZERO).isEmpty())
        assertSame(zero, comments.takeUntil(Duration.ofMillis(50)).single())
    }

    @Test
    fun overlayRetainsSourceOrderAcrossTiedTimestamps() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val messages = listOf("one", "two", "three").map { label ->
            item(50).apply {
                commentText = label
                position = BulletCommentsInfoItem.Position.TOP
                relativeFontSize = 1.0
            }
        }
        val comments = TimedComments(messages)
        instrumentation.runOnMainSync {
            val overlay = BulletCommentsView(instrumentation.targetContext)
            overlay.layout(0, 0, 640, 360)
            overlay.prepareQueues(false)
            val end = Duration.ofMillis(51)
            overlay.drawComments(comments.takeUntil(end), end)
            val views = checkNotNull(overlay.findViewById<ViewGroup>(R.id.bulletCommentsContainer))
            val labels = (0 until views.childCount).map {
                (views.getChildAt(it) as TextView).text.toString()
            }
            assertEquals(listOf("one", "two", "three"), labels)
            overlay.clearComments()
        }
    }

    @Test
    fun quietPlaybackAndLateSeekOnlyCheckRelevantTimes() {
        val comments = TimedComments(List(10_000) { item(60_000L + it) })
        reads = 0
        repeat(100) { assertTrue(comments.takeUntil(Duration.ofMillis(it * 50L)).isEmpty()) }
        assertTrue(reads <= 100)
        reads = 0
        comments.seek(Duration.ofMillis(69_997))
        assertEquals(3, comments.takeUntil(Duration.ofMillis(70_000)).size)
        assertTrue(reads <= 18)
    }
}
