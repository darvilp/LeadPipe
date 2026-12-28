package org.schabi.newpipe.local.playlist

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import androidx.preference.PreferenceManager
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.history.model.StreamHistoryEntity
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.local.dialog.PlaylistAppendDialog
import org.schabi.newpipe.local.dialog.PlaylistCreationDialog
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.local.history.WatchEdits
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.util.SortMode
import java.time.OffsetDateTime

@RunWith(AndroidJUnit4::class)
class PlaylistWorkflowTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun track(n: Int) = StreamEntity(
        0, 0, "https://example.org/watch/$n", "Episode $n • 制作", StreamType.VIDEO_STREAM,
        300, if (n % 2 == 0) "Alpha" else "Bravo"
    )

    @Test fun resetKeepsHistoryAndUndoRespectsNewerPlayback() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val manager = LocalPlaylistManager(db)
            val items = (1..3).map(::track)
            val folder = db.playlistFolderDao().create("Shows", emptyList(), emptyList())
            val id = manager.createInFolder("First", items, folder).blockingGet()
            assertEquals(listOf(id), db.playlistFolderDao().observe().blockingFirst().single().local)
            manager.createPlaylist("Second", listOf(track(1))).blockingGet()
            val first = db.playlistStreamDAO().getOrderedStreamsOf(id).blockingFirst().first().streamId
            val states = db.streamStateDAO()
            val history = db.streamHistoryDAO()
            states.upsert(StreamStateEntity(first, 150000))
            history.insert(StreamHistoryEntity(first, OffsetDateTime.now().minusDays(2), 4))
            val date = history.getLatestEntry(first)!!.accessDate
            val playlist = db.playlistStreamDAO()
            assertEquals(listOf(first), playlist.watchedForRemoval(id, true))
            assertTrue(playlist.watchedForRemoval(id, false).isEmpty())
            states.deleteState(first)
            assertEquals(listOf(first), playlist.watchedForRemoval(id, false))
            val legacyReset = WatchEdits.apply(db, listOf(track(1)), false)
            assertTrue(playlist.watchedForRemoval(id, true).isEmpty())
            assertEquals(1, WatchEdits.undo(db, legacyReset))
            assertNull(states.current(first))
            states.upsert(StreamStateEntity(first, 150000))
            val marked = WatchEdits.apply(db, items + track(1) + track(4).copy(duration = -1), true)
            assertEquals(3, marked.edits.size)
            assertEquals(1, marked.skipped)
            fun counts() = db.playlistStreamDAO().playlistWatchCounts.blockingFirst().map { it.finished }.sorted()
            assertEquals(listOf(1, 3), counts())
            val reset = WatchEdits.apply(db, listOf(track(1)), false)
            assertEquals(0L, states.current(first)!!.progressMillis)
            assertEquals(date, history.getLatestEntry(first)!!.accessDate)
            assertEquals(4L, history.getLatestEntry(first)!!.repeatCount)
            assertEquals(2, counts().sum())
            assertEquals(2, playlist.watchedForRemoval(id, true).size)
            assertEquals(2, playlist.watchedForRemoval(id, false).size)
            assertEquals(1, WatchEdits.undo(db, reset))
            assertEquals(listOf(1, 3), counts())
            val last = marked.edits.last().id
            states.upsert(StreamStateEntity(last, 35000))
            assertEquals(2, WatchEdits.undo(db, marked))
            assertEquals(35000L, states.current(last)!!.progressMillis)
            assertEquals(150000L, states.current(first)!!.progressMillis)
            assertNull(history.getLatestEntry(marked.edits[1].id))
        } finally {
            db.close()
        }
    }

    @Test fun largePlaylistsShareEveryLineWithReadOnlyAccess() {
        val rows = (1..4700).map { PlaylistStreamEntry(track(it), 0L, it.toLong(), it - 1) }
        for (titles in listOf(false, true)) {
            val small = PlaylistShare.prepare(context, "Shows", rows.take(2), titles)
            assertTrue(small.getStringExtra(Intent.EXTRA_TEXT)!!.contains(track(2).url))
            assertNull(small.clipData)
            val large = PlaylistShare.prepare(context, "Shows", rows, titles)
            assertFalse(large.hasExtra(Intent.EXTRA_TEXT))
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, large.flags)
            val uri = large.clipData!!.getItemAt(0).uri
            assertEquals("content", uri.scheme)
            val content = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            assertEquals(4700, Regex("https://example.org/watch/").findAll(content).count())
            assertTrue(content.contains(track(4700).url))
            assertEquals(titles, content.contains(track(4700).title))
        }
    }

    @Test fun channelSortKeepsManualTiesAndOriginalOrder() {
        val rows = (1..6).map { PlaylistStreamEntry(track(it), 0L, it.toLong(), it - 1) }
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                val adapter = LocalItemListAdapter(host)
                adapter.addItems(rows)
                adapter.sort(SortMode.ORIGIN_REVERSE)
                adapter.sort(SortMode.CHANNEL)
                assertEquals(listOf(1, 3, 5, 0, 2, 4).map(rows::get), adapter.itemsList)
                adapter.sort(SortMode.CHANNEL_REVERSE)
                assertEquals(listOf(0, 2, 4, 1, 3, 5).map(rows::get), adapter.itemsList)
                adapter.sort(SortMode.ORIGIN)
                assertEquals(rows, adapter.itemsList)
            }
        }
    }

    @Test fun createMusicPlaylistWithinAnEmptyFolder() {
        val db = NewPipeDatabase.getInstance(context)
        val manager = LocalPlaylistManager(db)
        val folders = db.playlistFolderDao()
        val name = "Songs " + System.nanoTime()
        val folder = folders.create(name, emptyList(), emptyList())
        val picker = PlaylistAppendDialog.newInstance(listOf(track(12)))
        fun contents() = folders.observe().blockingFirst().single { it.folder.uid == folder }.local
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { picker.showNow(it.supportFragmentManager, "picker") }
                val deadline = SystemClock.uptimeMillis() + 60000
                val index = folders.observe().blockingFirst().indexOfFirst { it.folder.uid == folder }
                var opened = false
                while (!opened && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity {
                        val list = picker.requireView().findViewById<RecyclerView>(R.id.playlist_list)
                        if (index >= 0) {
                            list.scrollToPosition(index)
                            val row = list.findViewHolderForAdapterPosition(index)?.itemView
                            val label = row?.findViewById<TextView>(R.id.folder_name)
                            if (label != null && label.text.contains(name)) opened = label.performClick()
                        }
                    }
                    SystemClock.sleep(100)
                }
                assertTrue("Open empty folder", opened)
                scenario.onActivity {
                    picker.requireView().findViewById<View>(R.id.newPlaylist).performClick()
                    it.supportFragmentManager.executePendingTransactions()
                }
                // Dialog.onShow runs after the fragment transaction on the main looper.
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity {
                    val create = it.supportFragmentManager.fragments.filterIsInstance<PlaylistCreationDialog>().single()
                    val dialog = create.requireDialog()
                    val save = dialog.findViewById<View>(android.R.id.button1)
                    assertFalse("Cannot save an empty name", save.isEnabled)
                    dialog.findViewById<EditText>(R.id.dialogEditText).setText("My mix")
                    val music = dialog.findViewById<CheckBox>(R.id.pin_music)
                    assertFalse("Create defaults to Video", music.isChecked)
                    music.performClick()
                    assertTrue(save.isEnabled)
                    save.performClick()
                }
                val newId = folders.observe().map { rows -> rows.single { it.folder.uid == folder }.local }
                    .filter { it.isNotEmpty() }.timeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .blockingFirst().single()
                val limit = SystemClock.uptimeMillis() + 20000
                while (!MusicPlaylists.isLocalPinned(context, newId) && SystemClock.uptimeMillis() < limit) {
                    SystemClock.sleep(100)
                }
                assertTrue(MusicPlaylists.isLocalPinned(context, newId))
                assertEquals(track(12).url, manager.getPlaylistStreams(newId).blockingFirst().single().streamEntity.url)
            }
        } finally {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            contents().forEach { id ->
                val key = MusicPlaylists.PINS_KEY
                prefs.edit().putStringSet(key, prefs.getStringSet(key, null).orEmpty() - "local:$id").apply()
                manager.deletePlaylist(id).blockingGet()
            }
            folders.delete(folder)
        }
    }

    @Test fun saveDialogSearchesAcrossFoldersAndAddsToTheSelectedList() {
        val db = NewPipeDatabase.getInstance(context)
        val manager = LocalPlaylistManager(db)
        val folders = db.playlistFolderDao()
        val name = "Road trips " + System.nanoTime()
        val folder = folders.create(name, emptyList(), emptyList())
        val id = manager.createInFolder("Scenic drives", listOf(track(10)), folder).blockingGet()
        val dialog = PlaylistAppendDialog.newInstance(listOf(track(11)))
        try {
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity {
                    dialog.showNow(it.supportFragmentManager, "picker")
                    dialog.requireView().findViewById<EditText>(R.id.playlist_search).setText(name)
                }
                val deadline = SystemClock.uptimeMillis() + 30000
                var clicked = false
                while (!clicked && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity {
                        val list = dialog.requireView().findViewById<RecyclerView>(R.id.playlist_list)
                        val row = list.findViewHolderForAdapterPosition(0)?.itemView
                        if (row != null && row.findViewById<TextView>(R.id.itemUploaderView)?.text == name) {
                            assertEquals(1, list.adapter?.itemCount)
                            assertEquals("Scenic drives", row.findViewById<TextView>(R.id.itemTitleView).text)
                            clicked = row.performClick()
                        }
                    }
                    SystemClock.sleep(100)
                }
                assertTrue("Folder name found in the live save dialog", clicked)
                val saved = manager.getPlaylistStreams(id).filter { it.size == 2 }
                    .timeout(20, java.util.concurrent.TimeUnit.SECONDS).blockingFirst()
                assertEquals(track(11).url, saved.last().streamEntity.url)
            }
        } finally {
            manager.deletePlaylist(id).blockingGet()
            folders.delete(folder)
        }
    }
}
