package org.schabi.newpipe.local

import android.database.sqlite.SQLiteConstraintException
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.widget.TextView
import androidx.core.view.descendants
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.reactivex.rxjava3.disposables.CompositeDisposable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.Migrations
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.local.LocalItemListAdapter.PlaylistFilter
import org.schabi.newpipe.local.bookmark.BookmarkFolders
import org.schabi.newpipe.local.bookmark.BookmarkFragment
import org.schabi.newpipe.local.bookmark.BookmarkOrder
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsManager
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.SortMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PlaylistFolderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext

    @get:Rule val migration = MigrationTestHelper(instrumentation,
        AppDatabase::class.java.canonicalName, FrameworkSQLiteOpenHelperFactory())

    @Test fun bookmarkScreenObservesFoldersOnStartupAndAfterReload() {
        val dao = NewPipeDatabase.getInstance(app).playlistFolderDao()
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val key = app.getString(R.string.saved_tabs_key)
        val tabs = prefs.getString(key, null)
        val name = "Folder ${System.nanoTime()}"
        val id = dao.create(name, emptyList(), emptyList())
        try {
            TabsManager.getManager(app).saveTabs(listOf(Tab.BlankTab()))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun awaitFolder(label: String) {
                    val deadline = SystemClock.uptimeMillis() + 30_000
                    do {
                        var visible = false
                        scenario.onActivity { activity ->
                            val screen = activity.supportFragmentManager
                                .findFragmentById(R.id.fragment_holder)!!.requireView()
                            visible = screen.findViewById<RecyclerView>(R.id.items_list)
                                .descendants.filterIsInstance<TextView>().any {
                                    it.id == R.id.folder_name && it.isShown && it.text.startsWith(label)
                                }
                        }
                        if (visible) return
                        SystemClock.sleep(100)
                    } while (SystemClock.uptimeMillis() < deadline)
                    throw AssertionError("Missing bookmark row for $label")
                }
                scenario.onActivity { activity ->
                    val manager = activity.supportFragmentManager
                    NavigationHelper.openBookmarksFragment(manager)
                    manager.executePendingTransactions()
                }
                awaitFolder(name)
                scenario.onActivity { activity ->
                    val screen = activity.supportFragmentManager.findFragmentById(R.id.fragment_holder)
                    (screen as BookmarkFragment).reloadContent()
                }
                dao.rename(id, "Updated $name")
                awaitFolder("Updated $name")
            }
        } finally {
            dao.delete(id)
            prefs.edit().putString(key, tabs).apply()
        }
    }

    @Test fun upgradeKeepsBothKindsAndRemovingFoldersNeverDeletesBookmarks() {
        val file = "folder-migration-test.db"
        try {
            migration.createDatabase(file, 909).use {
                it.execSQL("INSERT INTO playlists VALUES (1, 'Local', NULL, 0)")
                it.execSQL("INSERT INTO remote_playlists VALUES (1, 0, 'Online', 'url', NULL, NULL, 1, 1)")
            }
            migration.runMigrationsAndValidate(file, 910, true, Migrations.MIGRATION_909_910).close()
            val db = Room.databaseBuilder(app, AppDatabase::class.java, file).build()
            try {
                val dao = db.playlistFolderDao()
                fun rows() = dao.observe().blockingFirst()
                assertTrue(rows().isEmpty())
                val a = dao.create(" History ", listOf(1), listOf(1))
                assertEquals("History", rows().single().folder.name)
                assertThrows(SQLiteConstraintException::class.java) { dao.create("history", listOf(1), emptyList()) }
                assertThrows(IllegalArgumentException::class.java) { dao.rename(a, "   ") }
                assertThrows(SQLiteConstraintException::class.java) { dao.create("Bad", listOf(1), listOf(99)) }
                assertEquals(listOf(1L), rows().single().local)
                val b = dao.create("Drama", emptyList(), emptyList())
                dao.move(b, emptyList(), listOf(1))
                dao.rename(b, "Shows")
                assertEquals(listOf("History", "Shows"), rows().map { it.folder.name })
                assertEquals(listOf(1L), rows().first().local)
                assertTrue(rows().first().remote.isEmpty())
                assertEquals(listOf(1L), rows().last().remote)
                dao.move(null, listOf(1), emptyList())
                assertTrue(rows().first().local.isEmpty())
                dao.delete(b)
                assertEquals(listOf("Local", "Online"), MusicPlaylists.observe(app, db)
                    .blockingFirst().all.map { it.orderingName })
                dao.move(a, listOf(1), listOf(1))
                db.playlistRemoteDAO().deletePlaylist(1)
                assertTrue(rows().single().remote.isEmpty())
                assertEquals(listOf(1L), rows().single().local)
                db.playlistDAO().deletePlaylist(1)
                assertTrue(rows().single().local.isEmpty())
            } finally {
                db.close()
            }
        } finally {
            app.deleteDatabase(file)
        }
    }

    @Test fun folderNavigationSearchPinsAndDragKeepTheFullOrder() {
        val context = object : ContextThemeWrapper(app, R.style.LightTheme) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences("folder-test", mode)
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val subscriptions = CompositeDisposable()
        try {
            val first = db.playlistDAO().insert(PlaylistEntity("Season 1", "", 0))
            db.playlistDAO().insert(PlaylistEntity("Other", "", 1))
            val last = db.playlistRemoteDAO().insert(PlaylistRemoteEntity(
                0, "Season 2", "https://example.org/series", "", "Studio", 2L, 1L))
            val dao = db.playlistFolderDao()
            val shows = dao.create("Shows", listOf(first), listOf(last))
            dao.create("Courses", emptyList(), emptyList())
            fun read() = MusicPlaylists.observe(context, db).blockingFirst().all
            val rows = read()
            val order = BookmarkOrder(db, rows)
            MusicPlaylists.save(context, listOf(rows.last()))
            val ready = CountDownLatch(1)
            lateinit var adapter: LocalItemListAdapter
            lateinit var folders: BookmarkFolders
            lateinit var list: RecyclerView
            instrumentation.runOnMainSync {
                list = RecyclerView(context)
                adapter = LocalItemListAdapter(context)
                adapter.addItems(rows)
                folders = BookmarkFolders(list, adapter, dao, subscriptions, {
                    folders.render(PlaylistFilter.ALL, SortMode.ORIGIN, "")
                    ready.countDown()
                }, { throw it }, 0)
                folders.observe()
            }
            assertTrue(ready.await(30, TimeUnit.SECONDS))
            instrumentation.runOnMainSync {
                fun visible() = adapter.currentItemsList.map { (it as PlaylistLocalItem).orderingName }
                fun firstFolder() = adapter.onCreateViewHolder(list, adapter.getItemViewType(0))
                    .itemView.findViewById<TextView>(R.id.folder_name)
                assertEquals(listOf("Other"), visible())
                folders.render(PlaylistFilter.ALL, SortMode.SORT_NAME, "")
                assertTrue(firstFolder().text.startsWith("Courses"))
                adapter.filter("Season")
                folders.render(PlaylistFilter.ALL, SortMode.ORIGIN, "Season")
                assertEquals(listOf("Season 1", "Season 2"), visible())
                adapter.clearFilter()
                folders.render(PlaylistFilter.ALL, SortMode.ORIGIN, "")
                firstFolder().performClick()
                assertEquals(shows, folders.currentId)
                adapter.setPlaylistFilter(PlaylistFilter.MUSIC)
                folders.render(PlaylistFilter.MUSIC, SortMode.ORIGIN, "")
                assertEquals(listOf("Season 2"), visible())
                adapter.setPlaylistFilter(PlaylistFilter.ALL)
                folders.render(PlaylistFilter.ALL, SortMode.ORIGIN, "")
                assertTrue(adapter.swapItems(1, 2)) // Position zero is the up row.
                assertTrue(folders.back())
                assertEquals(listOf("Other"), visible())
            }
            order.save(adapter.itemsList).blockingAwait()
            assertEquals(listOf("Season 2", "Other", "Season 1"), read().map { it.orderingName })
            assertEquals("Season 2", MusicPlaylists.observe(context, db).blockingFirst().pinned.single().orderingName)
        } finally {
            subscriptions.dispose()
            MusicPlaylists.save(context, emptyList())
            db.close()
        }
    }
}
