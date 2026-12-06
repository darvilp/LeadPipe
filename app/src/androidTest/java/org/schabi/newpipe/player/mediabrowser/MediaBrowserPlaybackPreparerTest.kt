package org.schabi.newpipe.player.mediabrowser

import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.InfoItem.InfoType
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.PlayerService.PlayerType
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.InfoCache
import org.schabi.newpipe.util.SerializedCache
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MediaBrowserPlaybackPreparerTest {
    @Test
    fun playFromMediaIdStartsAMusicQueueAndPlainPlayResumes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val starts = LinkedBlockingQueue<Intent>()
        val resumes = LinkedBlockingQueue<Boolean>()
        val context = object : ContextWrapper(instrumentation.targetContext) {
            override fun startForegroundService(service: Intent): ComponentName? = startService(service)

            override fun startService(service: Intent): ComponentName? {
                starts.add(service)
                return null
            }
        }
        val serviceId = ServiceList.BiliBili.serviceId
        val url = "https://example.invalid/android-auto/track"
        val info = StreamInfo(serviceId, "track", url, "Track").apply {
            streamType = StreamType.AUDIO_STREAM
        }
        val cache = InfoCache.getInstance()
        cache.putInfo(serviceId, url, info, InfoType.STREAM)
        val mediaId = Uri.Builder().authority(ID_AUTHORITY).appendPath(ID_INFO_ITEM)
            .appendPath(ID_STREAM).appendPath(serviceId.toString())
            .appendQueryParameter(ID_URL, url).build().toString()
        val preparer = MediaBrowserPlaybackPreparer(
            context,
            { error, code -> throw AssertionError("Playback error $code: $error") },
            {},
            { resumes.add(it) },
        )

        try {
            instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(mediaId, true, null) }
            val intent = checkNotNull(starts.poll(8, TimeUnit.SECONDS))
            val key = checkNotNull(intent.getStringExtra(PlayerIntentConstants.PLAY_QUEUE_KEY))
            val queue = checkNotNull(SerializedCache.getInstance().take(key, PlayQueue::class.java))
            assertEquals(PlayerType.AUDIO.ordinal,
                intent.getIntExtra(PlayerIntentConstants.PLAYER_TYPE, -1))
            assertEquals(serviceId, queue.item?.serviceId)
            assertEquals(url, queue.item?.url)
            assertTrue(queue.isMusicMode)
            queue.dispose()

            instrumentation.runOnMainSync { preparer.onPrepare(true) }
            assertEquals(true, resumes.poll())
            assertTrue(starts.isEmpty())
        } finally {
            instrumentation.runOnMainSync { preparer.dispose() }
            cache.removeInfo(serviceId, url, InfoType.STREAM)
        }
    }
}
