package org.schabi.newpipe.player.playback

import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.source.MediaSource
import com.google.android.exoplayer2.source.SilenceMediaSource
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter
import io.reactivex.rxjava3.core.Single
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.mediaitem.StreamInfoResolver
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Runs a two-item ExoPlayer queue without using a live YouTube connection. */
@RunWith(AndroidJUnit4::class)
class QueueDnsPlaybackTest {
    @Test
    fun playsTheNextSourceAfterDnsReturnsWhileScreenIsOff() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("queueDnsPlaybackProbe") == "true")
        verifyHandoff(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    @Test
    fun firstItemCanPlayWhileTheSecondItemWaitsForDns() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("queueDnsPlaybackProbe") == "true")
        verifyHandoff(InstrumentationRegistry.getInstrumentation().targetContext, enqueueDuringPlayback = false)
    }

    private fun verifyHandoff(context: Context, enqueueDuringPlayback: Boolean = true) {
        val power = context.getSystemService(PowerManager::class.java)
        assertFalse("Turn the emulator screen off before running the test", power.isInteractive)
        val main = Handler(Looper.getMainLooper())
        fun <T> runOnMain(block: () -> T): T {
            val task = FutureTask(block)
            main.post(task)
            return task.get(40, SECONDS)
        }

        val firstPlaying = CountDownLatch(1)
        val nextLookupFailed = CountDownLatch(1)
        val nextPlaying = CountDownLatch(1)
        val nextSourceReady = AtomicBoolean(false)
        val dnsAvailable = AtomicBoolean(false)
        val firstUrl = "https://example.invalid/first"
        val nextUrl = "https://example.invalid/next"
        val (manager, queue, engine) = runOnMain {
            val player = ExoPlayer.Builder(context)
                .setTrackSelector(DefaultTrackSelector())
                .setBandwidthMeter(DefaultBandwidthMeter())
                .build()
            player.setWakeMode(C.WAKE_MODE_NETWORK)
            player.playWhenReady = true
            val initialItems = if (enqueueDuringPlayback) listOf(queueItem(firstUrl))
                else listOf(queueItem(firstUrl), queueItem(nextUrl))
            val playQueue = SinglePlayQueue(initialItems, 0)
            playQueue.init()
            val resolver = StreamInfoResolver { item ->
                Single.fromCallable {
                    if (item.url == nextUrl && !dnsAvailable.get()) {
                        nextLookupFailed.countDown()
                        throw ExtractionException(UnknownHostException("test DNS outage"))
                    }
                    StreamInfo(0, item.title, item.url, item.title)
                }
            }
            val listener = object : PlaybackListener {
                override fun isApproachingPlaybackEdge(timeToEndMillis: Long) =
                    player.isPlaying && player.duration - player.currentPosition < timeToEndMillis

                override fun onPlaybackBlock() { player.stop() }
                override fun onPlaybackUnblock(mediaSource: MediaSource) {
                    player.setMediaSource(mediaSource, false)
                    player.prepare()
                }
                override fun onPlaybackSynchronize(item: PlayerMediaItem, wasBlocked: Boolean) {
                    if (wasBlocked || player.currentMediaItemIndex != playQueue.index) {
                        player.seekToDefaultPosition(playQueue.index)
                    }
                }
                override fun sourceOf(item: PlayerMediaItem, info: StreamInfo): MediaSource {
                    val isNext = item.url == nextUrl
                    if (isNext) nextSourceReady.set(true)
                    return SilenceMediaSource.Factory().setTag(item)
                        .setDurationUs(if (isNext) 8_000_000L else 6_000_000L)
                        .createMediaSource()
                }
                override fun onPlaybackShutdown() = Unit
                override fun onPlayQueueEdited() = Unit
            }
            player.addListener(object : Player.Listener {
                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    val index = newPosition.mediaItemIndex
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && index in 0 until playQueue.size()) {
                        playQueue.index = index
                    }
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED && playQueue.index < playQueue.size() - 1) {
                        playQueue.offsetIndex(1)
                    }
                }
                override fun onPlayerError(error: PlaybackException) {
                    error.printStackTrace()
                }
                override fun onEvents(player: Player, events: Player.Events) {
                    if (player.isPlaying && player.currentMediaItemIndex == 0) firstPlaying.countDown()
                    if (player.isPlaying && player.currentMediaItemIndex == 1 && nextSourceReady.get()) {
                        nextPlaying.countDown()
                    }
                }
            })
            val createManager = MediaSourceManager::class.java.getDeclaredConstructor(
                Context::class.java, PlaybackListener::class.java, PlayQueue::class.java,
                StreamInfoResolver::class.java, Long::class.javaPrimitiveType,
                Long::class.javaPrimitiveType, Long::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            Triple(createManager.newInstance(context, listener, playQueue, resolver,
                100L, 30_000L, 500L), playQueue, player)
        }
        try {
            assertTrue("the first item played", firstPlaying.await(30, SECONDS))
            println("First item playing with screen off")
            if (enqueueDuringPlayback) {
                runOnMain { queue.append(PlayerMediaItem.forStreamInfoItem(queueItem(nextUrl))) }
            }
            assertTrue("DNS failed while loading the upcoming item", nextLookupFailed.await(30, SECONDS))
            println("Injected DNS failure while loading the next item")
            Thread.sleep(8000)
            dnsAvailable.set(true)
            println("Restored the resolver while the screen stayed off")
            assertTrue("the actual next source should play when DNS returns", nextPlaying.await(30, SECONDS))
            assertFalse("the screen stayed off through the handoff", power.isInteractive)
        } finally {
            runOnMain {
                manager.dispose()
                engine.release()
                queue.dispose()
            }
        }
    }

    private fun queueItem(url: String) = StreamInfoItem(0, url, url.substringAfterLast('/'), StreamType.AUDIO_STREAM)

    companion object {
        @JvmStatic
        fun main(args: Array<String>) {
            Looper.prepareMainLooper()
            val activityThread = Class.forName("android.app.ActivityThread")
            val threadInstance = activityThread.getMethod("systemMain").invoke(null)
            val systemContext = activityThread.getMethod("getSystemContext").invoke(threadInstance) as Context
            val context = object : ContextWrapper(systemContext.createPackageContext("com.android.shell", 0)) {
                override fun getApplicationContext(): Context = this
            }
            thread {
                try {
                    QueueDnsPlaybackTest().verifyHandoff(context, enqueueDuringPlayback = "prequeued" !in args)
                    println("PASS next audio source played after DNS recovery with screen off")
                    exitProcess(0)
                } catch (failure: Throwable) {
                    failure.printStackTrace()
                    exitProcess(1)
                }
            }
            Looper.loop()
        }
    }
}
