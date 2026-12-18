package org.schabi.newpipe.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.subscription.NotificationMode
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import java.time.OffsetDateTime

@RunWith(AndroidJUnit4::class)
class StreamNotificationHistoryTest {
    private lateinit var database: AppDatabase

    @Before
    fun open() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun close() = database.close()

    private fun subscribe(channel: String) = database.subscriptionDAO().insert(
        SubscriptionEntity().apply {
            name = channel
            url = "channel/$channel"
            serviceId = 0
            notificationMode = NotificationMode.ENABLED
        }
    )

    @Test
    fun shortPagesAndOrphanCleanupDoNotReplay107Videos() {
        val manager = FeedDatabaseManager(database)
        val counts = listOf(8, 8, 9, 9, 9)
        val ids = counts.indices.map { subscribe("channel$it") }
        fun refresh(sizes: List<Int>): Int {
            var alerts = 0
            database.runInTransaction {
                ids.forEachIndexed { i, id ->
                    val items = (1..sizes[i]).map { index ->
                        StreamInfoItem(0, "video/$i/$index", "Item", StreamType.VIDEO_STREAM).apply {
                            uploaderName = "channel$i"
                            duration = 60
                            uploadDate = DateWrapper(OffsetDateTime.now().minusDays(index.toLong()))
                        }
                    }
                    alerts += manager.newStreamsForNotification(id, items + items.first(), true).size
                    manager.upsertAll(id, items)
                }
            }
            manager.removeOrphansOrOlderStreams()
            assertEquals(sizes.sum(), database.streamDAO().all.blockingFirst().size)
            return alerts
        }
        val full = List(5) { 30 }
        assertEquals(0, refresh(full))
        assertEquals(0, refresh(counts))
        assertEquals(0, refresh(full))
        val updated = listOf(32, 30, 30, 30, 30)
        assertEquals(2, refresh(updated))
        assertEquals(0, refresh(updated))
    }

    @Test
    fun partialRefreshCannotFinishBaselineAndEmptySuccessCan() {
        val dao = database.streamNotificationHistoryDao()
        val id = subscribe("first")
        val other = subscribe("second")
        assertTrue(dao.record(id, listOf("one"), false, 1).isEmpty())
        assertTrue(dao.record(id, listOf("two"), true, 2).isEmpty())
        assertEquals(setOf("three"), dao.record(id, listOf("one", "three"), true, 3))
        assertTrue(dao.record(other, emptyList(), true, 4).isEmpty())
        assertEquals(setOf("one"), dao.record(other, listOf("one"), true, 5))
        dao.resetBaseline(id)
        assertTrue(dao.record(id, listOf("four"), true, 6).isEmpty())
        assertEquals(setOf("two"), dao.record(other, listOf("two"), true, 7))
        dao.resetAllBaselines()
        assertTrue(dao.record(other, listOf("three"), true, 8).isEmpty())
    }

    @Test
    fun pruningPreservesBaselineAndUnsubscribingRemovesHistory() {
        val dao = database.streamNotificationHistoryDao()
        val id = subscribe("first")
        dao.record(id, listOf("old"), true, 1)
        dao.record(id, listOf("recent"), true, 2)
        dao.prune(2)
        assertEquals(setOf("old"), dao.record(id, listOf("old", "recent"), true, 3))
        val sql = database.openHelper.writableDatabase
        sql.execSQL("DELETE FROM subscriptions WHERE uid = ?", arrayOf(id))
        sql.query("SELECT * FROM stream_notification_history").use { assertEquals(0, it.count) }
    }
}
