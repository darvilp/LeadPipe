package org.schabi.newpipe.player

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.IBinder
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.PlayQueueUpNextActionBinding
import org.schabi.newpipe.extractor.InfoItem.InfoType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.mediasession.PlayerServiceInterface
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.util.InfoCache
import java.lang.reflect.Proxy

@RunWith(AndroidJUnit4::class)
class PlayerUpNextActionTest {
    @Test
    fun splitActionAppendsCurrentAndWholeQueueSuggestionsWithoutChangingSelection() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val current = stream("current")
        val other = stream("other")
        val shared = stream("shared")
        val currentOnly = stream("current-only")
        val otherOnly = stream("other-only")
        val queue = SinglePlayQueue(listOf(current, other), 0)
        val cache = InfoCache.getInstance()
        val fixtures = listOf(
            info(current, listOf(shared, currentOnly)), info(other, listOf(otherOnly)),
            info(shared, emptyList()), info(currentOnly, emptyList()),
        )
        fixtures.forEach { cache.putInfo(it.serviceId, it.url, it, InfoType.STREAM) }

        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                var player: Player? = null
                try {
                    scenario.onActivity { activity ->
                        val service = LocalService(activity)
                        val serviceInterface = Proxy.newProxyInstance(
                            PlayerServiceInterface::class.java.classLoader,
                            arrayOf(PlayerServiceInterface::class.java),
                        ) { _, method, _ ->
                            when (method.name) {
                                "getInstance" -> service
                                "isLandscape" -> false
                                else -> error("Unexpected service method ${method.name}")
                            }
                        } as PlayerServiceInterface
                        val active = Player(serviceInterface)
                        player = active
                        active.setPlayQueue(queue)
                        val tag = PlayerMediaItem.Builder(PlayerMediaItem.forStreamInfo(fixtures[0]))
                            .uuid(checkNotNull(queue.item).uuid).build()
                        val metadata = Player::class.java.getDeclaredField("metadataController").apply {
                            isAccessible = true
                        }.get(active) as PlayerMetadataController
                        metadata.currentMetadata = tag

                        val binding = PlayQueueUpNextActionBinding.inflate(activity.layoutInflater)
                        activity.setContentView(binding.root)
                        active.queueController.bindUpNextAction(binding)
                        assertTrue(binding.addFromCurrent.performClick())
                        assertEquals(listOf("current", "other", "shared", "current-only"), titles(queue))
                        assertTrue(binding.addFromOptions.performClick())
                    }

                    val label = instrumentation.targetContext.getString(R.string.play_queue_add_from_whole_queue)
                    val deadline = SystemClock.uptimeMillis() + 8_000
                    var option: AccessibilityNodeInfo? = null
                    while (option == null && SystemClock.uptimeMillis() < deadline) {
                        val root = instrumentation.uiAutomation.rootInActiveWindow
                        option = root?.findAccessibilityNodeInfosByText(label)?.firstOrNull {
                            it.text?.toString() == label
                        }
                        if (option == null) SystemClock.sleep(100)
                    }
                    val bounds = Rect()
                    checkNotNull(option).getBoundsInScreen(bounds)
                    assertTrue("The whole-queue option should be visible", !bounds.isEmpty)
                    val downTime = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(
                            downTime, SystemClock.uptimeMillis(), action,
                            bounds.exactCenterX(), bounds.exactCenterY(), 0,
                        )
                        try {
                            instrumentation.sendPointerSync(event)
                        } finally {
                            event.recycle()
                        }
                    }

                    val addedBy = SystemClock.uptimeMillis() + 10_000
                    var observed = emptyList<String>()
                    while (observed.size < 7 && SystemClock.uptimeMillis() < addedBy) {
                        scenario.onActivity { observed = titles(queue) }
                        if (observed.size < 7) SystemClock.sleep(100)
                    }
                    assertEquals(
                        listOf("current", "other", "shared", "current-only", "shared", "other-only", "current-only"),
                        observed,
                    )
                    scenario.onActivity { assertEquals(0, queue.index) }
                } finally {
                    scenario.onActivity {
                        player?.let {
                            it.destroy()
                            it.trackSelector.release()
                        }
                    }
                }
            }
        } finally {
            fixtures.forEach { cache.removeInfo(it.serviceId, it.url, InfoType.STREAM) }
        }
    }

    private fun titles(queue: SinglePlayQueue) = queue.streams.map { it.title }

    private fun stream(name: String) = StreamInfoItem(
        0, "https://example.invalid/up-next-test/$name", name, StreamType.VIDEO_STREAM,
    )

    private fun info(item: StreamInfoItem, related: List<StreamInfoItem>) =
        StreamInfo(item.serviceId, item.name, item.url, item.name).apply {
            streamType = item.streamType
            relatedItems = related
        }

    private class LocalService(context: Context) : Service() {
        init {
            attachBaseContext(context)
        }

        override fun onBind(intent: Intent): IBinder? = null
    }
}
