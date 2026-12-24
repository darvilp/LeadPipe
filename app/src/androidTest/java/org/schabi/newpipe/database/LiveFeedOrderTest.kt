package org.schabi.newpipe.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.feed.service.FeedContentClassifier
import org.schabi.newpipe.local.feed.service.FeedStreamItem
import org.schabi.newpipe.local.feed.service.LiveStartLookup
import java.time.OffsetDateTime
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class LiveFeedOrderTest {
    private lateinit var db: AppDatabase
    private lateinit var manager: FeedDatabaseManager
    private val now = OffsetDateTime.now(ZoneOffset.UTC).withNano(0)

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
        ).allowMainThreadQueries().build()
        manager = FeedDatabaseManager(db)
        with(db.openHelper.writableDatabase) {
            execSQL("INSERT INTO subscriptions(uid, service_id, url, notification_mode) VALUES(1,0,'sub',1)")
            execSQL("INSERT INTO feed_group VALUES(1,'Group',0,0,7)")
            execSQL("INSERT INTO feed_group_subscription_join VALUES(1,1,NULL)")
        }
    }

    @After
    fun close() = db.close()

    private fun item(
        name: String,
        type: StreamType = StreamType.LIVE_STREAM,
        date: OffsetDateTime? = null
    ) = StreamInfoItem(0, name, name, type).apply {
        uploaderName = "Channel"
        if (date != null) uploadDate = DateWrapper(date)
    }

    @Test
    fun twoBroadcastsKeepIndependentPositionsThroughPartialAndCompleteRefreshes() {
        val live = item("old")
        val audio = item("audio", StreamType.AUDIO_LIVE_STREAM).apply {
            startAt = now.minusMinutes(10).toInstant().toEpochMilli()
        }
        val upload = item("upload", StreamType.VIDEO_STREAM, now.minusHours(1))
        val items = listOf(live, audio, upload)
        manager.upsertAll(1, items)
        val firstSeen = db.feedDAO().unresolvedLives(listOf(1L), 0).single().firstSeen
        assertTrue(LiveStartLookup.resolve(db, listOf(1L)) { now.minusMonths(4) })
        manager.upsertAllWithContent(1, emptyList(), complete = false)
        assertEquals(2, db.feedDAO().liveLinks(1).size)
        manager.upsertAll(1, items)
        manager.removeOrphansOrOlderStreams()
        assertTrue(db.feedDAO().unresolvedLives(listOf(1L), 0).isEmpty())
        assertEquals(firstSeen, db.feedDAO().liveLinks(1).single {
            it.link.liveStartedAt == now.minusMonths(4)
        }.link.liveFirstSeen)
        for (showPlayed in listOf(false, true)) {
            for (result in listOf(
                manager.getStreams(getPlayedStreams = showPlayed),
                manager.getStreams(1, showPlayed)
            )) {
                val rows = result.blockingGet(emptyList())
                assertEquals(listOf("audio", "upload", "old"), rows.map { it.stream.url })
                assertEquals(now.minusMonths(4), rows.last().feedDate)
                assertNull(rows.last().stream.uploadDate)
            }
        }
        assertTrue(manager.newStreamsForNotification(1, listOf(live, audio), true).isEmpty())
        manager.upsertAll(1, listOf(upload))
        assertTrue(db.feedDAO().liveLinks(1).isEmpty())
    }

    @Test
    fun partialPageRetainsMissingBroadcastButDropsFilteredArchives() {
        manager.upsertAll(1, listOf(item("missing"), item("ended"), item("old")))
        val missing = db.feedDAO().liveLinks(1).single { it.url == "missing" }
        val archives = listOf(
            item("ended", StreamType.POST_LIVE_STREAM),
            item("old", StreamType.VIDEO_STREAM, now.minusYears(2))
        ).map { FeedStreamItem(it, FeedContentClassifier.fromStream(it)) }
        manager.upsertAllWithContent(1, archives, now.minusDays(30), complete = false)
        assertEquals(listOf(missing), db.feedDAO().liveLinks(1))
        assertEquals(listOf("missing"), manager.getStreams().blockingGet(emptyList()).map { it.stream.url })
    }

    @Test
    fun failedLookupKeepsOriginalFirstSeenAndAnArchiveRejectsLateResponses() {
        val live = item("unresolved")
        manager.upsertAll(1, listOf(live))
        val dao = db.feedDAO()
        val request = dao.unresolvedLives(listOf(1L), 0).single()
        assertFalse(LiveStartLookup.resolve(db, listOf(1L)) { throw java.io.IOException() })
        manager.upsertAll(1, listOf(live))
        assertEquals(request.firstSeen, manager.getStreams().blockingGet(emptyList()).single().feedDate)
        manager.upsertAll(1, listOf(item("unresolved", StreamType.POST_LIVE_STREAM, now)))
        assertEquals(0, dao.setLiveStart(1, request.streamId, request.url, request.firstSeen, now.minusDays(2)))
        assertTrue(dao.liveLinks(1).isEmpty())
        assertEquals(now, manager.getStreams().blockingGet(emptyList()).single().feedDate)
    }

    @Test
    fun approximateLiveDateCannotBuryANewSightingBelowTheFeedLimit() {
        val live = item("undated").apply { uploadDate = DateWrapper(now.minusMonths(4), true) }
        val uploads = (1..500).map {
            item("upload$it", StreamType.VIDEO_STREAM, now.minusMinutes(it.toLong()))
        }
        manager.upsertAll(1, uploads + live)
        val sighting = db.feedDAO().liveLinks(1).single().link
        assertNull(sighting.liveStartedAt)
        val rows = manager.getStreams().blockingGet(emptyList())
        assertEquals(500, rows.size)
        assertEquals("undated", rows.first().stream.url)
        assertEquals(sighting.liveFirstSeen, rows.first().feedDate)
    }

    @Test
    fun liveStartDoesNotOverrideAnApproximateArchiveDateOrTheFeedLimit() {
        val old = item("live", date = now.minusDays(3))
        val uploads = (1..500).map {
            item("upload$it", StreamType.VIDEO_STREAM, now.minusMinutes(it.toLong()))
        }
        manager.upsertAll(1, uploads + old)
        manager.upsertAll(1, uploads + item("live"))
        val rows = manager.getStreams().blockingGet(emptyList())
        assertEquals(500, rows.size)
        assertEquals("upload500", rows.last().stream.url)
        manager.upsertAll(1, listOf(old))
        val archive = item("live", StreamType.VIDEO_STREAM).apply {
            uploadDate = DateWrapper(now, true)
        }
        manager.upsertAll(1, listOf(archive))
        assertEquals(now, manager.getStreams().blockingGet(emptyList()).single().feedDate)
    }
}
