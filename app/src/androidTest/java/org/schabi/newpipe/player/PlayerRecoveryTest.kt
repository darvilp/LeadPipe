package org.schabi.newpipe.player

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.exoplayer2.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.player.HeaderEnqueueNavigationTest.createPlayer
import org.schabi.newpipe.player.HeaderEnqueueNavigationTest.item
import org.schabi.newpipe.player.mediaitem.ExoMediaItems
import org.schabi.newpipe.player.mediasource.FailedMediaSource
import org.schabi.newpipe.player.playback.PlayerMediaSession
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import java.net.SocketTimeoutException

@RunWith(AndroidJUnit4::class)
class PlayerRecoveryTest {
    @Test
    fun automaticErrorsAreThrownWithoutAlsoBeingReportedOnTheTimeline() {
        val stream = SinglePlayQueue(item("first")).item!!
        val source = FailedMediaSource.of(stream, SocketTimeoutException("timeout"))
        assertThrows(SocketTimeoutException::class.java) { source.maybeThrowSourceInfoRefreshError() }
        assertTrue(ExoMediaItems.fromMediaItem(source.mediaItem).get().errors.isEmpty())

        val skipped = FailedMediaSource.of(stream, IllegalArgumentException("parse"))
        assertEquals(1, ExoMediaItems.fromMediaItem(skipped.mediaItem).get().errors.size)
    }

    @Test
    fun manualPlayAfterTwoTimeoutsRebuildsTheSourceAndKeepsTheQueue() {
        checkRetry { it.play() }
    }

    @Test
    fun mediaSessionPrepareAndPlayRebuildTheSourceOnlyOnce() {
        checkRetry { player ->
            val session = PlayerMediaSession(player, player.simpleExoPlayer)
            session.prepare()
            assertFalse(player.playWhenReady)
            session.play()
        }
    }

    private fun checkRetry(retry: (Player) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val manager = Player::class.java.getDeclaredField("playQueueManager")
                .apply { isAccessible = true }
            val player = createPlayer(instrumentation.targetContext)
            val queue = SinglePlayQueue(item("first"))
            queue.init()
            try {
                player.playQueue = queue
                player.initPlayer(true)
                queue.setRecovery(queue.index, 42_000L)
                val timeout = PlaybackException(
                    "Timeout", SocketTimeoutException(),
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                )
                player.onPlayerError(timeout)
                val automatic = manager.get(player)
                assertNotNull(automatic)
                player.onPlayerError(timeout)
                assertSame(automatic, manager.get(player))
                assertFalse(player.playWhenReady)

                retry(player)
                assertTrue(player.playWhenReady)
                assertSame(queue, player.playQueue)
                assertEquals(42_000L, queue.getRecoveryPosition(queue.index))
                assertNotSame(automatic, manager.get(player))
                val manual = manager.get(player)
                assertNotNull(manual)
                player.play()
                assertSame(manual, manager.get(player))
            } finally {
                player.destroy()
            }
        }
    }
}
