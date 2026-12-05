package org.schabi.newpipe.info_list

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import androidx.preference.PreferenceManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.InfoItem.InfoType
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.PlayerService.PlayerType
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.InfoCache
import org.schabi.newpipe.util.SerializedCache
import org.schabi.newpipe.util.ThemeHelper
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PlaylistQuickEnqueueTest {
    @Test
    fun albumRowTapAndHoldDispatchAllTracksInOrder() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val url = "https://www.youtube.com/playlist?list=OLAK5uy_fixturealbum"
        val constructor = PlaylistInfo::class.java.getDeclaredConstructor(
            Int::class.javaPrimitiveType, ListLinkHandler::class.java, String::class.java,
        ).apply { isAccessible = true }
        val playlist = constructor.newInstance(0, ServiceList.YouTube.playlistLHFactory.fromUrl(url), "Album")
        playlist.setRelatedItems(listOf(track("first"), track("second")))
        val cache = InfoCache.getInstance()
        cache.putInfo(0, url, playlist, InfoType.PLAYLIST)

        val starts = LinkedBlockingQueue<Intent>()
        val capture = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this

            override fun startForegroundService(service: Intent): ComponentName? {
                starts.add(service)
                return null
            }
        }
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val experimentalKey = context.getString(R.string.use_experimental_new_ui_key)
        val previousExperimental = prefs.all[experimentalKey] as? Boolean
        prefs.edit().putBoolean(experimentalKey, false).apply()

        try {
            lateinit var button: View
            instrumentation.runOnMainSync {
                val themed = ContextThemeWrapper(capture, ThemeHelper.getThemeForService(context, -1))
                val adapter = InfoListAdapter(themed)
                adapter.setQuickEnqueueEnabled(true)
                adapter.setMusicQueue(true)
                adapter.setInfoItemList(listOf(PlaylistInfoItem(0, url, "Album")))
                val holder = adapter.onCreateViewHolder(FrameLayout(themed), adapter.getItemViewType(0))
                adapter.onBindViewHolder(holder, 0)
                button = holder.itemView.findViewById(R.id.itemQuickEnqueue)
                assertEquals(View.VISIBLE, button.visibility)
                assertTrue(button.performClick())
            }
            assertIntent(checkNotNull(starts.poll(8, TimeUnit.SECONDS)), PlayerIntentConstants.ENQUEUE)

            instrumentation.runOnMainSync { assertTrue(button.performLongClick()) }
            assertIntent(checkNotNull(starts.poll(8, TimeUnit.SECONDS)), PlayerIntentConstants.ENQUEUE_NEXT)
            assertTrue(starts.isEmpty())
        } finally {
            cache.removeInfo(0, url, InfoType.PLAYLIST)
            val edit = prefs.edit()
            if (previousExperimental == null) edit.remove(experimentalKey)
            else edit.putBoolean(experimentalKey, previousExperimental)
            edit.apply()
        }
    }

    private fun assertIntent(intent: Intent, action: String) {
        assertTrue(intent.getBooleanExtra(action, false))
        assertTrue(intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_IN_ORDER, false))
        assertEquals(PlayerType.AUDIO.ordinal, intent.getIntExtra(PlayerIntentConstants.PLAYER_TYPE, -1))
        val key = checkNotNull(intent.getStringExtra(PlayerIntentConstants.PLAY_QUEUE_KEY))
        val queue = checkNotNull(SerializedCache.getInstance().take(key, PlayQueue::class.java))
        assertEquals(listOf("first", "second"), queue.streams.map { it.title })
        assertTrue(queue.isMusicMode)
        queue.dispose()
    }

    private fun track(name: String) =
        StreamInfoItem(0, "https://example.invalid/album-quick-enqueue/$name", name, StreamType.VIDEO_STREAM)
}
