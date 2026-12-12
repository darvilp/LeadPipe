package org.schabi.newpipe.player

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.ProgressBar
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.InfoItem.InfoType
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.player.helper.CacheFactory
import org.schabi.newpipe.player.helper.PlayerDataSource
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.InfoCache
import org.schabi.newpipe.util.NavigationHelper

@RunWith(AndroidJUnit4::class)
class BufferAheadPlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun nextItemIsCachedBeforeTransitionAndASecondPlayerReusesTheBytes() {
        assumeTrue(BuildConfig.BUFFER_AHEAD_PROTOTYPE)
        val media = instrumentation.context.assets.open("player-mode-fixture.mp4").use { it.readBytes() }
        GatedMediaServer(media).use { first ->
            GatedMediaServer(media).use { next ->
                probe(first, next, media.size.toLong())
            }
        }
    }

    private fun probe(first: GatedMediaServer, next: GatedMediaServer, fileLength: Long) {
        val infos = listOf(fixture(first), fixture(next))
        val cache = InfoCache.getInstance()
        infos.forEach { cache.putInfo(it.serviceId, it.url, it, InfoType.STREAM) }
        val nextInfo = infos[1]
        val nextKey = PlayerHelper.cacheKeyOf(nextInfo, nextInfo.videoStreams.single())
        val queue = SinglePlayQueue(infos.map {
            StreamInfoItem(it.serviceId, it.url, it.name, StreamType.VIDEO_STREAM)
        }, 0)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val intent = NavigationHelper.getPlayerIntent(
                        activity, DeviceUtils.getPlayerServiceClass(), queue, false, true,
                    ).putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerService.PlayerType.VIDEO.ordinal)
                        .putExtra(PlayerIntentConstants.REPEAT_MODE, 0)
                    ContextCompat.startForegroundService(activity, intent)
                }
                ActivityScenario.launch(PlayQueueActivity::class.java).use { queueScreen ->
                    try {
                        assertTrue(first.awaitRequest())
                        assertEquals(0, next.requestCount())
                        await("both queue bars stay hidden until the first item buffers") {
                            var connected = false
                            queueScreen.onActivity {
                                connected = it.player?.playQueue?.size() == 2 &&
                                    it.bufferBar(0)?.visibility == View.GONE &&
                                    it.bufferBar(1)?.visibility == View.GONE
                            }
                            connected
                        }
                        first.release()
                        next.release()
                        await("only the next item shows buffered progress while the first plays") {
                            val fullyCached = CacheFactory.cachedPrefixLength(nextKey, fileLength) == fileLength
                            var playingFirst = false
                            queueScreen.onActivity {
                                val engine = it.player?.simpleExoPlayer
                                val nextBar = it.bufferBar(1)
                                playingFirst = engine?.isPlaying == true && engine.currentMediaItemIndex == 0
                                    && it.bufferBar(0)?.visibility == View.GONE
                                    && nextBar?.isShown == true && nextBar.progress > 0
                            }
                            fullyCached && playingFirst
                        }
                        queueScreen.onActivity { it.player?.simpleExoPlayer?.pause() }
                        next.rejectMediaRequests()
                        val requests = next.requestCount()
                        verifyCachedPlayback(instrumentation.targetContext, next.url(), nextKey)
                        assertEquals(requests, next.requestCount())
                    } finally {
                        queueScreen.onActivity { it.player?.service?.stopService() }
                    }
                }
            }
        } finally {
            infos.forEach { cache.removeInfo(it.serviceId, it.url, InfoType.STREAM) }
        }
    }

    private fun PlayQueueActivity.bufferBar(row: Int): ProgressBar? =
        findViewById<RecyclerView>(R.id.play_queue).findViewHolderForAdapterPosition(row)
            ?.itemView?.findViewById(R.id.itemBufferBar)

    private fun verifyCachedPlayback(context: Context, url: String, key: String) {
        lateinit var player: ExoPlayer
        instrumentation.runOnMainSync {
            val dataSource = PlayerDataSource(context, "LeadPipe Buffer Test",
                DefaultBandwidthMeter.Builder(context).build())
            val source = dataSource.progressiveFactory(emptyMap(), true).createMediaSource(
                MediaItem.Builder().setUri(url).setCustomCacheKey(key).build(),
            )
            player = ExoPlayer.Builder(context).build()
            player.setMediaSource(source)
            player.prepare()
            player.play()
        }
        try {
            await("fresh player reached ten seconds from disk", timeoutMs = 20_000) {
                var played = false
                instrumentation.runOnMainSync {
                    check(player.playerError == null) { player.playerError.toString() }
                    played = player.currentPosition >= 10_000
                }
                played
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }
    }

    private fun fixture(server: GatedMediaServer): StreamInfo {
        val id = "buffer-ahead-" + System.nanoTime()
        return StreamInfo(ServiceList.BiliBili.serviceId, id, "https://example.invalid/" + id, id).apply {
            streamType = StreamType.VIDEO_STREAM
            duration = 30
            description = Description.EMPTY_DESCRIPTION
            uploaderName = "Buffer test"
            videoStreams = listOf(VideoStream.Builder().setId(id).setContent(server.url(), true)
                .setMediaFormat(MediaFormat.MPEG_4).setResolution("144p").setIsVideoOnly(false)
                .setCacheable(true).build())
        }
    }

    private fun await(label: String, timeoutMs: Long = 15_000, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            SystemClock.sleep(50)
        }
        throw AssertionError("Timed out waiting for $label")
    }
}
