package org.schabi.newpipe.local.playlist

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.reactivex.rxjava3.disposables.CompositeDisposable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.history.model.StreamHistoryEntity
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistStreamEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.history.StreamProgress
import java.time.OffsetDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PlaylistProgressTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var db: AppDatabase
    private val queries = AtomicInteger()
    private val subscriptions = CompositeDisposable()

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(instrumentation.targetContext, AppDatabase::class.java)
            .setQueryCallback(RoomDatabase.QueryCallback { sql, _ ->
                if (sql.startsWith("SELECT s.url, st.progress_time")) queries.incrementAndGet()
            }, java.util.concurrent.Executor { it.run() })
            .build()
    }

    @After
    fun close() {
        instrumentation.runOnMainSync { subscriptions.dispose() }
        db.close()
    }

    private fun insert(service: Int, url: String): Long = db.streamDAO().insert(
        StreamEntity(serviceId = service, url = url, title = url, streamType = StreamType.VIDEO_STREAM,
            duration = 100, uploader = "", thumbnailUrl = "image-$url")
    )

    @Test
    fun batchesByServiceAndStopsDeliveringToRecycledRows() {
        val first = insert(1, "same")
        val second = insert(2, "same")
        db.streamStateDAO().insert(StreamStateEntity(first, 12_000))
        db.streamStateDAO().insert(StreamStateEntity(second, 45_000))
        val progress = StreamProgress(db.streamStateDAO())
        val values = LinkedBlockingQueue<Long>()
        val other = LinkedBlockingQueue<Long>()
        val recycled = AtomicInteger()
        val missing = CountDownLatch(1)
        val initial = CountDownLatch(30)
        lateinit var duplicate: io.reactivex.rxjava3.disposables.Disposable
        instrumentation.runOnMainSync {
            repeat(30) {
                subscriptions.add(progress.observe(1, "same") { value ->
                    if (value == 12_000L) initial.countDown()
                })
            }
            subscriptions.add(progress.observe(1, "same") { values.add(it ?: -1) })
            duplicate = progress.observe(1, "same") { recycled.incrementAndGet() }
            subscriptions.add(duplicate)
            subscriptions.add(progress.observe(2, "same") { other.add(it ?: -1) })
            subscriptions.add(progress.observe(1, "absent") { if (it == null) missing.countDown() })
            progress.observe(1, "same") { recycled.incrementAndGet() }.dispose()
        }
        assertTrue(initial.await(20, TimeUnit.SECONDS))
        assertTrue(missing.await(20, TimeUnit.SECONDS))
        assertEquals(12_000L, values.poll(20, TimeUnit.SECONDS))
        assertEquals(45_000L, other.poll(20, TimeUnit.SECONDS))
        assertEquals(2, queries.get())
        instrumentation.runOnMainSync { duplicate.dispose() }
        db.streamStateDAO().upsert(StreamStateEntity(first, 18_000))
        assertEquals(18_000L, values.poll(20, TimeUnit.SECONDS))
        db.streamStateDAO().deleteState(first)
        assertEquals(-1L, values.poll(20, TimeUnit.SECONDS))
        assertEquals(1, recycled.get())
        assertTrue(other.isEmpty())
    }

    @Test
    fun cleanupUsesOneSnapshotAndDistinguishesZeroFromMissingState() {
        val id = db.playlistDAO().insert(PlaylistEntity("test", "image-1", 0))
        val streams = (1..6).map { insert(1, it.toString()) }
        val order = streams.take(5) + streams.first()
        order.forEachIndexed { index, stream ->
            db.playlistStreamDAO().insert(PlaylistStreamEntity(id, stream, index))
        }
        // The fifth entry is unwatched. The sixth belongs to history only.
        (streams.take(4) + streams.last()).forEach {
            db.streamHistoryDAO().insert(StreamHistoryEntity(it, OffsetDateTime.now(), 1))
        }
        db.streamStateDAO().insert(StreamStateEntity(streams[1], 0))
        db.streamStateDAO().insert(StreamStateEntity(streams[2], 74_999))
        db.streamStateDAO().insert(StreamStateEntity(streams[3], 75_000))
        val manager = LocalPlaylistManager(db)
        val finished = manager.getWatchedIds(id, false).blockingGet()
        assertEquals(setOf(streams[0], streams[3]), finished)
        assertEquals(setOf(streams[0], streams[2], streams[3]), manager.getWatchedIds(id, true).blockingGet())
        val entries = manager.getPlaylistStreams(id).firstOrError().blockingGet()
        val duplicates = PlaylistCleanup(true, emptySet(), "image-1")
        val extra = duplicates.removals(entries.reversed())
        assertEquals(listOf(entries.last()), extra)
        assertFalse(duplicates.removesThumbnail(extra))
        assertTrue(duplicates.removals(entries.dropLast(1)).isEmpty())
        val cleanup = manager.watchedCleanup(id, false).blockingGet()
        val removed = cleanup.removals(entries)
        assertTrue(cleanup.removesThumbnail(removed))
        val kept = entries - removed.toSet()
        assertEquals(listOf(streams[1], streams[2], streams[4]), kept.map { it.streamId })
        assertTrue(cleanup.removals(kept).isEmpty())
        manager.updateJoin(id, kept.map { it.streamId }).blockingAwait()
        db.streamStateDAO().upsert(StreamStateEntity(streams[1], 99_000))
        assertTrue(cleanup.removals(kept).isEmpty())
        assertEquals(3, manager.getPlaylistStreams(id).firstOrError().blockingGet().size)
    }
}
