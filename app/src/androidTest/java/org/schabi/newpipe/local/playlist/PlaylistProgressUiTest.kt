package org.schabi.newpipe.local.playlist

import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.preference.PreferenceManager
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.history.model.StreamHistoryEntity
import org.schabi.newpipe.database.playlist.PlaylistLastView
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.databinding.LocalPlaylistHeaderBinding
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsManager
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.SortMode
import java.time.OffsetDateTime

@RunWith(AndroidJUnit4::class)
class PlaylistProgressUiTest {
    private fun video(n: Int) = StreamEntity(
        0, 0, "https://example.org/$n", "Episode $n", StreamType.VIDEO_STREAM, 1200, "Uploader"
    )

    @Test fun sharedStateBeforeAddingToAnotherPlaylistAndClearingPlaybackPositions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val manager = LocalPlaylistManager(db)
            val dao = db.playlistStreamDAO()
            manager.createPlaylist("One", (1..6).map(::video)).blockingGet()
            val id = dao.playlistMetadata.blockingFirst().single().uid
            val entries = dao.getOrderedStreamsOf(id).blockingFirst()
            val start = OffsetDateTime.now().minusDays(1)
            entries.forEachIndexed { i, entry ->
                val ms = listOf(0L, 1140000L, 480000L, 1200000L, 0L, 0L)[i]
                if (ms > 0) {
                    db.streamStateDAO().upsert(StreamStateEntity(entry.streamId, ms))
                    db.streamHistoryDAO().insert(StreamHistoryEntity(entry.streamId, start.plusMinutes(i.toLong()), 1))
                }
            }
            manager.createPlaylist("Two", listOf(video(2), video(3), video(2))).blockingGet()
            assertEquals(listOf(2, 2), dao.playlistWatchCounts.blockingFirst().map { it.finished })
            val dates = dao.getPlaylistLastViews(id).blockingFirst().associate { it.streamId to it.lastViewed }
            assertTrue(dates.getValue(entries[2].streamId) < dates.getValue(entries[3].streamId))
            val current = PlaylistProgress(dao.getOrderedStreamsOf(id).blockingFirst(), dates, true)
            assertEquals(2, current.watched)
            assertEquals(480000L, current.resumeMs)
            assertEquals(4320L, current.secondsLeft)
            db.streamStateDAO().deleteAll()
            assertTrue(dao.playlistWatchCounts.blockingFirst().isEmpty())
            assertFalse(PlaylistProgress(dao.getOrderedStreamsOf(id).blockingFirst(), dates, true).started)
        } finally {
            db.close()
        }
    }

    @Test fun menuAndFilterFollowProgressAcrossModesWithoutChangingTheFullPlaylist() {
        val rows = listOf(0L, 1200000L, 480000L, 1200000L, 0L, 0L).mapIndexed { i, ms ->
            PlaylistStreamEntry(video(i + 1), ms, i + 1L, i)
        }
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                val binding = LocalPlaylistHeaderBinding.inflate(host.layoutInflater)
                host.setContentView(binding.root)
                val adapter = LocalItemListAdapter(host)
                adapter.sortMode = SortMode.ORIGIN
                val controls = PlaylistProgressControls(host, binding, adapter)
                val menu = PopupMenu(host, binding.root).apply { inflate(R.menu.menu_local_playlist) }.menu
                controls.prepare(menu)
                assertFalse(menu.findItem(R.id.playlist_play_remaining).isVisible)
                adapter.addItems(rows)
                controls.onHistory(listOf(PlaylistLastView(3, 1), PlaylistLastView(4, 2)))
                assertTrue(binding.playlistProgress.isVisible)
                assertEquals(2, binding.watchedBar.progress)
                assertEquals(6, binding.watchedBar.max)
                assertTrue(binding.continueTitle.text.contains("Episode 3"))
                assertEquals("8:00", binding.continueTime.text.toString())
                assertTrue(binding.timeLeft.text.contains("1:12:00"))
                assertTrue(menu.findItem(R.id.playlist_play_remaining).isVisible)
                assertTrue(menu.findItem(R.id.playlist_enqueue_remaining).isVisible)
                assertTrue(controls.select(R.id.playlist_unfinished_only))
                assertEquals(listOf(rows[0], rows[2], rows[4], rows[5]), adapter.currentItemsList)
                adapter.filter("Episode 2")
                assertTrue(adapter.currentItemsList.isEmpty())
                adapter.clearFilter()
                assertEquals(4, adapter.currentItemsList.size)
                assertEquals(rows, adapter.itemsList)
                assertTrue(binding.showAllVideos.isVisible)
                assertTrue(binding.showAllVideos.performClick())
                assertEquals(rows, adapter.currentItemsList)
                controls.select(R.id.playlist_unfinished_only)
                controls.modeChanged(true)
                assertFalse(binding.playlistProgress.isVisible)
                assertFalse(menu.findItem(R.id.playlist_enqueue_remaining).isVisible)
                assertEquals(rows, adapter.currentItemsList)
                controls.modeChanged(false)
                adapter.clearStreamItemList()
                adapter.addItems(rows.map { it.copy(progressMillis = 1200000) })
                controls.refresh()
                assertFalse(binding.continuePlaylist.isVisible)
                assertEquals(host.getString(R.string.playlist_progress_done), binding.timeLeft.text)
                assertFalse(menu.findItem(R.id.playlist_play_remaining).isVisible)
            }
        }
    }

    @Test fun openPlaylistAndUpdateHistoryWhileVisible() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val key = app.getString(R.string.saved_tabs_key)
        val previous = prefs.getString(key, null)
        val db = NewPipeDatabase.getInstance(app)
        val manager = LocalPlaylistManager(db)
        val name = "Wild places " + System.nanoTime()
        val streams = (1..6).map { video(it).copy(url = "https://example.org/" + System.nanoTime() + "/" + it) }
        manager.createPlaylist(name, streams).blockingGet()
        val id = manager.playlists.blockingFirst().single { it.name == name }.uid
        try {
            TabsManager.getManager(app).saveTabs(listOf(Tab.BlankTab()))
            val states = db.streamStateDAO()
            states.upsert(StreamStateEntity(streams[1].uid, 1200000))
            states.upsert(StreamStateEntity(streams[2].uid, 480000))
            states.upsert(StreamStateEntity(streams[3].uid, 1200000))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { host ->
                    NavigationHelper.openLocalPlaylistFragment(host.supportFragmentManager, id, name)
                }
                fun awaitCount(count: Int) {
                    val deadline = SystemClock.uptimeMillis() + 30000
                    do {
                        var visible = false
                        scenario.onActivity { host ->
                            val text = host.findViewById<TextView>(R.id.watched_count)
                            visible = text?.isShown == true &&
                                text.text == host.getString(R.string.playlist_progress_count, count, 6)
                        }
                        if (visible) return
                        SystemClock.sleep(100)
                    } while (SystemClock.uptimeMillis() < deadline)
                    throw AssertionError("Expected $count watched in the playlist header")
                }
                awaitCount(2)
                scenario.onActivity { host ->
                    assertTrue(host.findViewById<TextView>(R.id.continue_title).text.contains("Episode 3"))
                    val toggle = host.findViewById<View>(R.id.playlist_stream_count)
                    assertTrue(toggle.performClick())
                    assertFalse(host.findViewById<View>(R.id.playlist_progress).isVisible)
                    assertTrue(toggle.performClick())
                }
                states.upsert(StreamStateEntity(streams[2].uid, 1200000))
                awaitCount(3)
            }
        } finally {
            manager.deletePlaylist(id).blockingGet()
            db.streamDAO().delete(streams)
            prefs.edit().putString(key, previous).apply()
        }
    }
}
