package org.schabi.newpipe.local.history

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.history.model.StreamHistoryEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class FeedPersistenceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val cutoff = OffsetDateTime.parse("2025-04-01T00:00:00Z")
    private val lookups = AtomicInteger()
    private val writes = AtomicInteger()
    private lateinit var db: AppDatabase
    private lateinit var feed: FeedDatabaseManager

    @Before
    fun setup() {
        val mutation = Regex("^(INSERT|UPDATE|DELETE).*\\b(streams|feed)\\b", RegexOption.IGNORE_CASE)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .setQueryCallback(RoomDatabase.QueryCallback { sql, _ ->
                if (sql.startsWith("SELECT * FROM streams WHERE")) lookups.incrementAndGet()
                if (mutation.containsMatchIn(sql)) writes.incrementAndGet()
            }, Executor { it.run() })
            .build()
        feed = FeedDatabaseManager(db)
    }

    @After
    fun close() = db.close()

    private fun subscription(name: String) = db.subscriptionDAO().insert(SubscriptionEntity().apply {
        serviceId = 0
        url = name
    })

    private fun item(url: String, service: Int = 0) =
        StreamInfoItem(service, url, url, StreamType.VIDEO_STREAM).apply {
            uploadDate = DateWrapper(cutoff.plusDays(1).plusNanos(123))
            duration = 120
        }

    @Test
    fun refreshBatchesByServiceAndSkipsUnchangedWrites() {
        val sub = subscription("channel")
        val streams = (1..30).map { item("url-$it") } + item("url-1", 1)
        assertTrue(feed.upsertAll(sub, streams, cutoff).isEmpty())
        assertEquals(2, lookups.get())
        assertTrue(writes.get() > 0)
        lookups.set(0)
        writes.set(0)
        assertTrue(feed.upsertAll(sub, streams, cutoff, collectNewStreams = true).isEmpty())
        assertEquals(2, lookups.get())
        assertEquals(0, writes.get())
        assertEquals(31, db.feedDAO().linkedStreams(sub).size)
    }

    @Test
    fun linksAndNotificationsRespectFirstSeenDatesAndSubscriptions() {
        val sub = subscription("first")
        val other = subscription("other")
        val video = item("video")
        val duplicate = item("video")
        val boundary = item("boundary").apply { uploadDate = DateWrapper(cutoff) }
        val old = item("old").apply { uploadDate = DateWrapper(cutoff.minusDays(1)) }
        val live = StreamInfoItem(0, "live", "live", StreamType.LIVE_STREAM)
        val fresh = feed.upsertAll(sub, listOf(video, duplicate, old, boundary, live), cutoff, true)
        assertEquals(listOf(video, duplicate), fresh)
        assertEquals(3, db.feedDAO().linkedStreams(sub).size)
        assertTrue(feed.upsertAll(other, listOf(video), cutoff, true).isEmpty())
        val shared = db.feedDAO().linkedStreams(other).single()
        val replacement = item("replacement")
        assertEquals(listOf(replacement), feed.upsertAll(sub, listOf(live, replacement), cutoff, true))
        assertFalse(shared in db.feedDAO().linkedStreams(sub))
        feed.upsertAll(sub, emptyList(), cutoff)
        assertTrue(db.feedDAO().linkedStreams(sub).isEmpty())
        assertEquals(listOf(shared), db.feedDAO().linkedStreams(other))
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use {
            assertEquals(0, it.count)
        }
    }

    @Test
    fun bulkUpsertChunksUrlsAndKeepsOrderPrecisionAndKnownDuration() {
        val dao = db.streamDAO()
        val batch = (1..501).map { StreamEntity(item("url-$it")) }
        val ids = dao.upsertAll(batch)
        assertEquals(2, lookups.get())
        val approximate = batch.first().copy(
            uid = 0, duration = -1, uploadDate = cutoff, isUploadDateApproximation = true
        )
        val duplicate = approximate.copy(title = "new title")
        assertEquals(
            listOf(ids.first(), ids.last(), ids.first()),
            dao.upsertAll(listOf(approximate, batch.last(), duplicate))
        )
        val row = dao.getStream(0, "url-1").blockingFirst().single()
        assertEquals("new title", row.title)
        assertEquals(120L, row.duration)
        assertEquals(cutoff.plusDays(1), row.uploadDate)
        assertEquals(false, row.isUploadDateApproximation)
    }

    @Test
    fun waitingForDurationAllowsConcurrentHistoryAndProgressWrites() {
        val history = HistoryRecordManager(context, db)
        val stream = StreamEntity(item("delayed"))
        val id = db.streamDAO().insert(stream)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val result = history.markAsWatched(Single.fromCallable {
            entered.countDown()
            check(release.await(30, SECONDS))
            stream
        }).test()
        try {
            assertTrue(entered.await(10, SECONDS))
            Single.fromCallable {
                db.streamStateDAO().upsert(StreamStateEntity(id, 12_000))
                db.streamHistoryDAO().insert(StreamHistoryEntity(id, cutoff, 3))
            }.subscribeOn(Schedulers.io()).test().awaitDone(10, SECONDS).assertComplete()
        } finally {
            release.countDown()
        }
        result.awaitDone(10, SECONDS).assertResult(0L)
        assertEquals(3L, db.streamHistoryDAO().getLatestEntry(id)!!.repeatCount)
        assertEquals(120_000L, db.streamStateDAO().getState(id).blockingFirst().single().progressMillis)
        val failure = IOException("duration unavailable")
        history.markAsWatched(Single.error<StreamEntity>(failure)).test()
            .awaitDone(10, SECONDS).assertError(failure)
        assertEquals(1, db.streamHistoryDAO().all.blockingFirst().size)
    }
}
