package org.schabi.newpipe.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.subscription.ChannelSettingsStore
import org.schabi.newpipe.database.subscription.NotificationMode
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.local.subscription.ChannelDraft
import org.schabi.newpipe.sync.DbDiff
import org.schabi.newpipe.sync.DbDiff.reader
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class SelectiveRefreshTest {
    private lateinit var db: AppDatabase
    private lateinit var store: ChannelSettingsStore

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
        ).build()
        store = ChannelSettingsStore(db)
        val sql = db.openHelper.writableDatabase
        for (id in 1..8) {
            sql.execSQL(
                "INSERT INTO subscriptions (uid, service_id, url, name, notification_mode) VALUES (?,0,?,?,?)",
                arrayOf<Any>(id, "url$id", "Channel $id", if (id == 3 || id == 6) 0 else 1)
            )
        }
        sql.execSQL("INSERT INTO feed_last_updated VALUES (1,1),(2,10),(3,NULL),(5,60),(6,20),(7,NULL)")
        sql.execSQL("INSERT INTO feed_group (uid,name,icon_id,sort_order) VALUES (1,'A',0,0),(2,'B',0,1)")
        sql.execSQL("INSERT INTO feed_group_subscription_join (group_id,subscription_id) " +
            "VALUES (1,1),(1,2),(1,3),(1,4),(1,5),(1,7),(1,8),(2,1),(2,6)")
    }

    @After
    fun close() = db.close()

    @Test
    fun strictMirrorFiltersRefreshAndGroupEditsLeaveInvisibleMembershipsAlone() {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO subscription_memberships VALUES(2,'phone'),(7,'phone')")
        sql.execSQL("INSERT INTO subscription_mirror VALUES('phone')")
        val cutoff = Instant.ofEpochMilli(50).atOffset(ZoneOffset.UTC)
        val feed = db.feedDAO()
        assertEquals(listOf(2L, 7L), feed.getAllOutdated(cutoff).blockingFirst().map { it.uid }.sorted())
        assertEquals(1L, feed.notLoadedCountForGroup(1).blockingFirst())
        assertEquals(10L, feed.oldestSubscriptionUpdate(1).blockingFirst().first().toInstant().toEpochMilli())
        db.feedGroupDAO().updateSubscriptionsForGroup(1, listOf(2L))
        db.subscriptionDAO().stopMirroring()
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 8L),
            db.subscriptionDAO().getSubscriptionsForCurrentGroup(1).blockingFirst().map { it.uid }.sorted())
    }

    @Test
    fun candidatesAndFailureIndicatorsShareTheSameExclusions() {
        val cutoff = Instant.ofEpochMilli(50).atOffset(ZoneOffset.UTC)
        val feed = db.feedDAO()
        fun List<SubscriptionEntity>.ids() = map { it.uid }.sorted()
        assertEquals(7, feed.getAllOutdated(cutoff).blockingFirst().size)
        store.save(mapOf(1L to false, 3L to false, 4L to false), emptyMap())
        assertEquals(listOf(2L, 6L, 7L, 8L), feed.getAllOutdated(cutoff).blockingFirst().ids())
        assertEquals(listOf(2L, 7L, 8L), feed.getAllOutdatedForGroup(1, cutoff).blockingFirst().ids())
        assertEquals(listOf(6L), feed.getAllOutdatedForGroup(2, cutoff).blockingFirst().ids())
        assertEquals(listOf(2L, 5L, 7L, 8L), feed.getOutdatedWithNotificationMode(
            cutoff.plusSeconds(1), NotificationMode.ENABLED).blockingFirst().ids())
        assertEquals(listOf(7L), feed.getNotLoadedSubscriptions().ids())
        assertEquals(listOf(7L, 8L), feed.getNotLoadedSubscriptionsForGroup(1).ids())
        assertEquals(1L, feed.notLoadedCount().blockingFirst())
        assertEquals(2L, feed.notLoadedCountForGroup(1).blockingFirst())
        assertEquals(10L, feed.oldestSubscriptionUpdateFromAll().blockingFirst().first().toInstant().toEpochMilli())
        assertEquals(10L, feed.oldestSubscriptionUpdate(1).blockingFirst().first().toInstant().toEpochMilli())
        assertFalse(5L in feed.getAllOutdated(cutoff.plusNanos(10_000_000)).blockingFirst().ids())
        assertEquals(8, db.subscriptionDAO().all.blockingFirst().size)
        store.save((1L..8L).associateWith { false }, emptyMap())
        assertTrue(feed.getAllOutdated(cutoff).blockingFirst().isEmpty())
        assertEquals(0L, feed.notLoadedCountForGroup(1).blockingFirst())
        assertTrue(store.toggle(1L) == true)
        assertEquals(listOf(1L), feed.getAllOutdatedForGroup(2, cutoff).blockingFirst().ids())
    }

    @Test
    fun notificationBulkEditsSkipPausedRowsAndRetainOtherDraftChanges() {
        val dao = db.subscriptionDAO()
        val rows = dao.observeSettings(1, "Channel").blockingFirst()
        val draft = ChannelDraft()
        val matches = rows.take(4)
        draft.set(matches.take(1), false, false)
        draft.set(matches, true, false)
        assertEquals(setOf(2L, 4L), draft.alerts.keys)
        assertTrue(draft.checked(rows.first(), true))
        store.save(draft.refresh, draft.alerts)
        val settings = dao.observeSettings(-1, "").blockingFirst()
        assertFalse(settings.first().refreshEnabled)
        assertEquals(listOf(1L, 5L, 7L, 8L), settings.filter { it.alertsEnabled }.map { it.channel.uid })
        assertTrue(store.toggle(1L) == true)
        assertTrue(dao.settingsForIds(listOf(1L)).single().alertsEnabled)
    }

    @Test
    fun staleMetadataAndRepeatedSavesDoNotOverwriteOtherSettings() {
        val dao = db.subscriptionDAO()
        val stale = dao.settingsForIds(listOf(1)).single()
        store.save(mapOf(1L to false), mapOf(1L to false))
        stale.channel.name = "Updated name"
        dao.updateMetadata(stale.channel)
        val current = dao.settingsForIds(listOf(1)).single()
        assertEquals("Updated name", current.channel.name)
        assertFalse(current.refreshEnabled)
        assertFalse(current.alertsEnabled)
        store.save(emptyMap(), mapOf(1L to true))
        assertNotEquals(current, dao.settingsForIds(listOf(1)).single())
    }

    @Test
    fun resumeIsSilentAndRepeatedSaveDoesNotResetHistory() {
        val history = db.streamNotificationHistoryDao()
        history.record(1, listOf("before"), true, 1)
        store.toggle(1)
        store.toggle(1)
        assertTrue(history.record(1, listOf("partial"), false, 2).isEmpty())
        assertTrue(history.record(1, listOf("missed"), true, 3).isEmpty())
        store.save(mapOf(1L to true), mapOf(1L to true))
        assertEquals(setOf("new"), history.record(1, listOf("before", "partial", "missed", "new"), true, 4))
        assertTrue(history.record(1, listOf("new"), true, 5).isEmpty())
    }

    @Test
    fun matchingDatabaseTransfersCarryPausesAndResumes() {
        val peer = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
        ).build()
        try {
            val source = db.openHelper.readableDatabase.reader()
            val target = peer.openHelper.writableDatabase
            val tables = DbDiff.tables(source)
            assertTrue(tables.any { it.name == "feed_refresh_pauses" })
            store.toggle(1)
            peer.runInTransaction { DbDiff.replaceAll(target, source, tables) }
            assertFalse(peer.subscriptionDAO().settingsForIds(listOf(1)).single().refreshEnabled)
            store.toggle(1)
            store.toggle(2)
            val ops = tables.map { DbDiff.collect(target.reader(), source, it) }
            peer.runInTransaction { DbDiff.apply(target, ops) }
            val rows = peer.subscriptionDAO().settingsForIds(listOf(1, 2))
            assertEquals(listOf(2L), rows.filterNot { it.refreshEnabled }.map { it.channel.uid })
        } finally {
            peer.close()
        }
    }

    @Test
    fun bulkEditsAreBoundedAndIgnoreDeletedRows() {
        db.runInTransaction {
            for (id in 9..1100) {
                db.openHelper.writableDatabase.execSQL(
                    "INSERT INTO subscriptions (uid,service_id,url,notification_mode) VALUES (?,0,?,0)",
                    arrayOf<Any>(id, "url$id")
                )
            }
        }
        store.save((1L..1101L).associateWith { false }, emptyMap())
        assertTrue(db.subscriptionDAO().observeSettings(-1, "").blockingFirst().none { it.refreshEnabled })
        store.save((1L..1101L).associateWith { true }, (1L..1101L).associateWith { true })
        assertTrue(db.subscriptionDAO().observeSettings(-1, "").blockingFirst().all { it.refreshEnabled && it.alertsEnabled })
        assertNull(store.toggle(1101))
    }
}
