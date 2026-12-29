package us.shandian.giga.get

import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class DownloadResumeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun resumeWaitsOffMainAndOnlyStartsOnce() = exerciseResume(cancel = false)

    @Test
    fun pauseCancelsQueuedResume() = exerciseResume(cancel = true)

    private fun exerciseResume(cancel: Boolean) {
        val release = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val checkedStorage = CountDownLatch(1)
        val checkedTooSoon = AtomicInteger()
        val starts = AtomicInteger()
        val writer = thread {
            while (release.count > 0) {
                try {
                    if (!release.await(30, TimeUnit.SECONDS)) break
                } catch (_: InterruptedException) {
                    // Model a reader whose I/O doesn't return immediately on interruption.
                    interrupted.countDown()
                }
            }
        }
        val mission = object : DownloadMission(
            arrayOf("http://localhost/fixture"), null, 'v', null, instrumentation.targetContext
        ) {
            override fun hasInvalidStorage(): Boolean {
                if (writer.isAlive || Looper.myLooper() == Looper.getMainLooper()) checkedTooSoon.incrementAndGet()
                starts.incrementAndGet()
                checkedStorage.countDown()
                return true // Stop before network or storage access.
            }
        }
        mission.mHandler = Handler(Looper.getMainLooper())
        mission.threads = arrayOf(writer)
        mission.running = true
        val responsive = CountDownLatch(1)
        try {
            mission.mHandler.post {
                mission.pause()
                repeat(5) { mission.start() }
                mission.mHandler.post { responsive.countDown() }
            }
            assertTrue("UI blocked by previous writer", responsive.await(4, TimeUnit.SECONDS))
            assertTrue(interrupted.await(5, TimeUnit.SECONDS))
            assertTrue(mission.isRunningOrPending)
            assertFalse(mission.running)
            assertEquals(0, starts.get())
            if (cancel) {
                instrumentation.runOnMainSync { mission.pause() }
                assertFalse(mission.isRunningOrPending)
            }
        } finally {
            release.countDown()
            writer.join(5_000)
        }
        if (cancel) {
            assertFalse(checkedStorage.await(1, TimeUnit.SECONDS))
            assertEquals(0, starts.get())
        } else {
            assertTrue(checkedStorage.await(10, TimeUnit.SECONDS))
            assertEquals(1, starts.get())
        }
        assertEquals(0, checkedTooSoon.get())
    }
}
