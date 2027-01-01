package org.schabi.newpipe.player.playback

import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.exoplayer2.source.MediaSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PlaybackProgressTest {
    @Test
    fun noIndependentEdgePollingAndRapidTicksAreCoalesced() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val queue = SinglePlayQueue(emptyList(), 0)
        val polled = CountDownLatch(1)
        val gaps = mutableListOf<Long>()
        val listener = object : PlaybackListener {
            override fun isApproachingPlaybackEdge(timeToEndMillis: Long): Boolean {
                gaps.add(timeToEndMillis)
                polled.countDown()
                return false
            }

            override fun onPlaybackBlock() = Unit
            override fun onPlaybackUnblock(mediaSource: MediaSource) = Unit
            override fun onPlaybackSynchronize(item: PlayerMediaItem, wasBlocked: Boolean) = Unit
            override fun sourceOf(item: PlayerMediaItem, info: StreamInfo): MediaSource? = null
            override fun onPlaybackShutdown() = Unit
            override fun onPlayQueueEdited() = Unit
        }
        lateinit var manager: MediaSourceManager
        instrumentation.runOnMainSync {
            queue.init()
            manager = MediaSourceManager(instrumentation.targetContext, listener, queue)
        }
        try {
            // Longer than the old independent two-second interval.
            assertFalse(polled.await(2300, TimeUnit.MILLISECONDS))
            instrumentation.runOnMainSync {
                repeat(3) { manager.onPlaybackProgress() }
                assertEquals(listOf(30_000L), gaps)
            }
        } finally {
            instrumentation.runOnMainSync {
                manager.dispose()
                queue.dispose()
            }
        }
    }
}
