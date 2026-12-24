package org.schabi.newpipe.local

import android.view.ContextThemeWrapper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.reactivex.rxjava3.core.Completable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.LocalItemListAdapter.PlaylistFilter
import org.schabi.newpipe.local.bookmark.BookmarkOrder
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import org.schabi.newpipe.player.music.AllMusic
import org.schabi.newpipe.player.music.MusicPlaylists
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BookmarkOrderTest {
    @Test fun successiveSaves() = checkOrder(delayFirst = false)
    @Test fun dragWhileFirstSaveIsPending() = checkOrder(delayFirst = true)

    private fun checkOrder(delayFirst: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = object : ContextThemeWrapper(instrumentation.targetContext, R.style.LightTheme) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences("bookmark-order-regression", mode)
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val resume = CountDownLatch(1)
        try {
            fun local(name: String, position: Long) {
                val id = db.playlistDAO().insert(PlaylistEntity(name, "", position))
                val song = StreamEntity(
                    serviceId = 0, url = "https://example.org/$name", title = name,
                    streamType = StreamType.VIDEO_STREAM, duration = 60, uploader = "Artist"
                )
                LocalPlaylistManager(db).appendToPlaylist(id, listOf(song)).blockingGet()
            }
            fun remote(name: String, position: Long) {
                db.playlistRemoteDAO().insert(PlaylistRemoteEntity(
                    0, name, "https://example.org/list/$name", "", "Artist", position, 1L
                ))
            }
            local("A", 0)
            remote("X", 1)
            local("B", 2)
            local("Y", 3)
            remote("C", 4)
            remote("Z", 5)
            fun read() = MusicPlaylists.observe(context, db).firstOrError().blockingGet().all
            fun names() = read().map { it.orderingName }
            val original = read()
            MusicPlaylists.save(context, original.filterIndexed { i, _ -> i % 2 == 0 })
            val order = BookmarkOrder(db, original)
            lateinit var adapter: LocalItemListAdapter
            instrumentation.runOnMainSync {
                adapter = LocalItemListAdapter(context).apply {
                    setUseItemHandle(true)
                    addItems(original)
                }
            }
            fun move(filter: PlaylistFilter): Completable {
                lateinit var save: Completable
                instrumentation.runOnMainSync {
                    adapter.setPlaylistFilter(filter)
                    assertTrue(adapter.swapItems(1, 0))
                    save = order.save(adapter.itemsList)
                }
                return save
            }
            if (delayFirst) {
                db.transactionExecutor.execute { resume.await(10, TimeUnit.SECONDS) }
            }
            val first = move(PlaylistFilter.MUSIC).test()
            if (!delayFirst) {
                first.awaitDone(5, TimeUnit.SECONDS).assertComplete()
                assertEquals(listOf("B", "X", "A", "Y", "C", "Z"), names())
            }
            val second = move(PlaylistFilter.VIDEO).test()
            resume.countDown()
            first.awaitDone(5, TimeUnit.SECONDS).assertComplete()
            second.awaitDone(5, TimeUnit.SECONDS).assertComplete()
            assertEquals(listOf("B", "Y", "A", "X", "C", "Z"), names())
            assertEquals("B", AllMusic.start(context, db = db).blockingGet().queue?.item?.title)
        } finally {
            resume.countDown()
            MusicPlaylists.save(context, emptyList())
            db.close()
        }
    }
}
