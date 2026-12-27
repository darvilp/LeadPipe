package org.schabi.newpipe.local

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.reactivex.rxjava3.disposables.CompositeDisposable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.local.LocalItemListAdapter.PlaylistFilter
import org.schabi.newpipe.local.bookmark.BookmarkDrag
import org.schabi.newpipe.local.bookmark.BookmarkFolders
import org.schabi.newpipe.local.bookmark.BookmarkList
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.util.OnClickGesture
import org.schabi.newpipe.util.SortMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BookmarkDragTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var list: BookmarkList
    private lateinit var adapter: LocalItemListAdapter
    private lateinit var drag: BookmarkDrag
    private var commits = 0

    @Test fun releaseReordersButCancelAndFolderDropRestoreCrossedRows() {
        val app = instrumentation.targetContext
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val subscriptions = CompositeDisposable()
        try {
            val dao = db.playlistFolderDao()
            db.playlistDAO().insert(PlaylistEntity("Local", "", 0))
            val online = db.playlistRemoteDAO().insert(PlaylistRemoteEntity(
                0, "Online", "https://example.org/list", "", "Studio", 1, 1))
            dao.create("First", emptyList(), emptyList())
            val destination = dao.create("Second", emptyList(), emptyList())
            val rows = MusicPlaylists.observe(app, db).blockingFirst().all
            val ready = CountDownLatch(1)
            val filed = CountDownLatch(1)
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { host ->
                    host.setContentView(R.layout.fragment_bookmarks)
                    list = host.findViewById(R.id.items_list)
                    list.itemAnimator = null
                    adapter = LocalItemListAdapter(host)
                    adapter.setUseItemHandle(true)
                    adapter.addItems(rows)
                    list.adapter = adapter
                    lateinit var folders: BookmarkFolders
                    folders = BookmarkFolders(list, adapter, dao, subscriptions, {
                        folders.render(PlaylistFilter.ALL, SortMode.ORIGIN, "")
                        if (adapter.currentItemsList.size == 1) filed.countDown()
                        ready.countDown()
                    }, { throw it }, 0)
                    drag = BookmarkDrag(list, adapter, folders) { commits++ }
                    adapter.setSelectedListener(object : OnClickGesture<LocalItem>() {
                        override fun selected(item: LocalItem) = error("Drag opened a playlist")
                        override fun drag(item: LocalItem, holder: RecyclerView.ViewHolder) {
                            drag.begin(item as PlaylistLocalItem, holder, true)
                        }
                    })
                    folders.observe()
                }
                assertTrue(ready.await(30, TimeUnit.SECONDS))
                crossRow(MotionEvent.ACTION_CANCEL)
                scenario.onActivity {
                    assertEquals(rows, adapter.itemsList)
                    assertEquals(0, commits)
                }
                crossRow(MotionEvent.ACTION_UP)
                scenario.onActivity {
                    assertEquals(rows.reversed(), adapter.itemsList)
                    assertEquals(1, commits)
                }
                crossRow(MotionEvent.ACTION_UP, intoFolder = true)
                assertTrue(filed.await(30, TimeUnit.SECONDS))
                scenario.onActivity {
                    assertEquals(rows.reversed(), adapter.itemsList)
                    assertEquals(1, commits)
                    drag.detach()
                    subscriptions.clear()
                }
                val result = dao.observe().blockingFirst().single { it.folder.uid == destination }
                assertEquals(listOf(online), result.remote)
                assertTrue(result.local.isEmpty())
            }
        } finally {
            subscriptions.dispose()
            db.close()
        }
    }

    /** Use the actual handle and cross the other row before releasing or entering the header. */
    private fun crossRow(end: Int, intoFolder: Boolean = false) {
        instrumentation.waitForIdleSync()
        val down = SystemClock.uptimeMillis()
        var x = 0f
        var y = 0f
        fun send(action: Int) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                list.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
        instrumentation.runOnMainSync {
            fun row(index: Int) = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
            val source = row(if (intoFolder) 1 else 2)
            val handle = source.findViewById<View>(R.id.itemHandle)
            val bounds = Rect(0, 0, handle.width, handle.height)
            list.offsetDescendantRectToMyCoords(handle, bounds)
            x = bounds.exactCenterX()
            y = bounds.exactCenterY()
            val original = adapter.itemsList.toList()
            send(MotionEvent.ACTION_DOWN)
            assertTrue("Block pending saves from the first touch", drag.isDragging())
            val distance = if (intoFolder) row(2).height + 4 else -row(1).height - 4
            y += distance / 2f
            send(MotionEvent.ACTION_MOVE)
            y += distance / 2f
            send(MotionEvent.ACTION_MOVE)
            assertEquals("Expected a provisional reorder", original.reversed(), adapter.itemsList)
            if (intoFolder) {
                y = row(0).height * 0.75f
                send(MotionEvent.ACTION_MOVE)
            }
        }
        if (intoFolder) SystemClock.sleep(450)
        instrumentation.runOnMainSync {
            send(end)
            assertTrue("Release pending saves", !drag.isDragging())
        }
    }
}
