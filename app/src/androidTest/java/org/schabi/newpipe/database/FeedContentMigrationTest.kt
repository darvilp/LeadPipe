package org.schabi.newpipe.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.Migrations.MIGRATION_901_902
import org.schabi.newpipe.database.Migrations.MIGRATION_902_903
import org.schabi.newpipe.database.feed.model.FeedContentSelection
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.feed.service.FeedStreamItem
import java.time.OffsetDateTime

@RunWith(AndroidJUnit4::class)
class FeedContentMigrationTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java.canonicalName,
        FrameworkSQLiteOpenHelperFactory()
    )

    @After
    fun deleteDatabase() {
        ApplicationProvider.getApplicationContext<Context>().deleteDatabase(TEST_DATABASE)
    }

    @Test
    fun newPipeBackupsKeepSubscriptionsThumbnailsAndPlaylistOrder() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (version in 6..9) {
            // NewPipe 6-9 share our 6 schema except for these two tables and their indexes.
            migrationHelper.createDatabase(TEST_DATABASE, 6).use { db ->
                db.execSQL("DROP TABLE playlists")
                db.execSQL("DROP TABLE remote_playlists")
                val thumbnail = if (version == 6) "thumbnail_url TEXT" else "thumbnail_stream_id INTEGER NOT NULL"
                val order = if (version == 9) ", display_index INTEGER NOT NULL" else ""
                db.execSQL("CREATE TABLE playlists (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "name TEXT, is_thumbnail_permanent INTEGER NOT NULL, $thumbnail$order)")
                db.execSQL("CREATE TABLE remote_playlists (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "service_id INTEGER NOT NULL, name TEXT, url TEXT, thumbnail_url TEXT, " +
                    "uploader TEXT$order, stream_count INTEGER)")
                db.execSQL("CREATE UNIQUE INDEX index_remote_playlists_service_id_url ON remote_playlists(service_id, url)")
                if (version < 9) {
                    db.execSQL("CREATE INDEX index_playlists_name ON playlists(name)")
                    db.execSQL("CREATE INDEX index_remote_playlists_name ON remote_playlists(name)")
                }
                db.execSQL("INSERT INTO subscriptions(uid, service_id, url, name, notification_mode) " +
                    "VALUES (1, 0, 'url', 'Studio', 1)")
                db.execSQL("INSERT INTO streams(uid, service_id, url, title, stream_type, duration, uploader, thumbnail_url) " +
                    "VALUES(1, 0, 'video', 'Film', 'VIDEO_STREAM', 30, 'Studio', 'cover')")
                val cover = if (version == 6) "'cover'" else "1"
                val index = if (version == 9) ", 5" else ""
                db.execSQL("INSERT INTO playlists VALUES(1, 'Mix', 1, $cover$index)")
                db.execSQL("INSERT INTO remote_playlists VALUES(1, 0, 'Saved', 'url', 'thumb', 'Studio'$index, 7)")
                db.execSQL("INSERT INTO playlist_stream_join VALUES(1, 1, 0)")
                db.version = version
            }

            val path = context.getDatabasePath(TEST_DATABASE).absolutePath
            NewPipeDatabase.migrateBackup(context, path)
            val room = Room.databaseBuilder(context, AppDatabase::class.java, TEST_DATABASE).build()
            try {
                val dao = room.subscriptionDAO()
                assertEquals("Studio", dao.localSubscriptions().single().name)
                val channel = dao.settingsForIds(listOf(1L)).single()
                assertEquals(true, channel.refreshEnabled)
                assertEquals(true, channel.alertsEnabled)
                room.openHelper.readableDatabase.query(
                    "SELECT p.thumbnail_url, p.display_index, r.display_index, r.stream_count " +
                        "FROM playlists p JOIN playlist_stream_join j ON p.uid=j.playlist_id " +
                        "CROSS JOIN remote_playlists r"
                ).use {
                    assertEquals(true, it.moveToFirst())
                    assertEquals("cover", it.getString(0))
                    assertEquals(if (version == 9) 5 else 0, it.getInt(1))
                    assertEquals(if (version == 9) 5 else 0, it.getInt(2))
                    assertEquals(7, it.getInt(3))
                }
            } finally {
                room.close()
                context.deleteDatabase(TEST_DATABASE)
            }
        }
    }

    @Test
    fun selectiveRefreshUpgradeKeepsSubscriptionsHistoryAndOwnership() {
        migrationHelper.createDatabase(TEST_DATABASE, 906).use { db ->
            db.execSQL("INSERT INTO subscriptions (uid,service_id,url,notification_mode) " +
                "VALUES (1,0,'one',1),(2,0,'two',0),(3,0,'three',1)")
            db.execSQL("INSERT INTO subscription_memberships VALUES (1,'local'),(1,'peer'),(2,'peer'),(3,'local')")
            db.execSQL("INSERT INTO subscription_sync_revisions VALUES ('peer',42)")
            db.execSQL("INSERT INTO feed_group (uid,name,icon_id,sort_order) VALUES (1,'Group',0,0)")
            db.execSQL("INSERT INTO feed_group_subscription_join VALUES (1,1,4)")
            db.execSQL("INSERT INTO feed_last_updated VALUES (1,123)")
            db.execSQL("INSERT INTO stream_notification_history VALUES (1,'stream1',123)")
            insertStream(db, 1, "VIDEO_STREAM")
            db.execSQL("INSERT INTO feed (stream_id,subscription_id,content_selection) VALUES (1,1,4)")
        }
        migrationHelper.runMigrationsAndValidate(
            TEST_DATABASE, 910, true, Migrations.MIGRATION_906_907,
            Migrations.MIGRATION_907_908, Migrations.MIGRATION_908_909, Migrations.MIGRATION_909_910
        ).use { db ->
            fun scalar(query: String): Long = db.query(query).use {
                assertEquals(true, it.moveToFirst())
                it.getLong(0)
            }
            assertEquals(0L, scalar("SELECT COUNT(*) FROM feed_refresh_pauses"))
            assertEquals(0L, scalar("SELECT COUNT(*) FROM subscription_mirror"))
            assertEquals(0L, scalar("SELECT COUNT(*) FROM subscription_hidden"))
            assertEquals(0L, scalar("SELECT COUNT(*) FROM subscription_versions"))
            assertEquals(4L, scalar("SELECT COUNT(*) FROM subscription_memberships"))
            assertEquals(42L, scalar("SELECT revision FROM subscription_sync_revisions"))
            assertEquals(2L, scalar("SELECT SUM(notification_mode) FROM subscriptions"))
            assertEquals(4L, scalar("SELECT content_selection_override FROM feed_group_subscription_join"))
            assertEquals(123L, scalar("SELECT last_updated FROM feed_last_updated"))
            assertEquals(123L, scalar("SELECT seen_at FROM stream_notification_history"))
            assertEquals(4L, scalar("SELECT content_selection FROM feed"))
            db.execSQL("INSERT INTO feed_refresh_pauses VALUES (2)")
            db.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        }
        val db = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext(), AppDatabase::class.java, TEST_DATABASE
        ).build()
        try {
            val rows = db.subscriptionDAO().settingsForIds(listOf(1, 2, 3))
            assertEquals(listOf(2L), rows.filterNot { it.refreshEnabled }.map { it.channel.uid })
            db.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions WHERE uid=2")
            db.openHelper.readableDatabase.query("SELECT * FROM feed_refresh_pauses").use {
                assertEquals(0, it.count)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun liveDatesBackfillOnlyActiveBroadcastsAndKeepPausedFeedLinks() {
        migrationHelper.createDatabase(TEST_DATABASE, 907).use { db ->
            db.execSQL("INSERT INTO subscriptions (uid, service_id, url, notification_mode) " +
                "VALUES (1, 0, 'one', 1), (2, 0, 'two', 0)")
            db.execSQL("INSERT INTO feed_refresh_pauses VALUES (1)")
            db.execSQL("INSERT INTO feed_last_updated VALUES (1, 1234)")
            insertStream(db, 1, "LIVE_STREAM")
            insertStream(db, 2, "AUDIO_LIVE_STREAM")
            insertStream(db, 3, "POST_LIVE_STREAM")
            insertStream(db, 4, "VIDEO_STREAM")
            db.execSQL("UPDATE streams SET upload_date=1000, is_upload_date_approximation=0 WHERE uid=1")
            db.execSQL("INSERT INTO feed(stream_id, subscription_id, content_selection) " +
                "VALUES (1,1,4), (2,2,4), (3,1,4), (4,1,1)")
        }
        migrationHelper.runMigrationsAndValidate(
            TEST_DATABASE, 908, true, Migrations.MIGRATION_907_908
        ).use { db ->
            db.query("SELECT stream_id FROM feed WHERE " +
                "(stream_id=1 AND live_first_seen=1234 AND live_started_at=1000) OR " +
                "(stream_id=2 AND live_first_seen>0 AND live_started_at IS NULL) OR " +
                "(stream_id IN (3,4) AND live_first_seen IS NULL AND live_started_at IS NULL)"
            ).use { assertEquals(4, it.count) }
            db.query("SELECT * FROM feed_refresh_pauses").use { assertEquals(1, it.count) }
            db.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
        }
    }

    @Test
    fun notificationHistorySeedsOnlyEnabledSubscriptionsWithoutChangingFeed() {
        migrationHelper.createDatabase(TEST_DATABASE, 904).use { db ->
            db.execSQL(
                "INSERT INTO subscriptions (uid, service_id, url, name, notification_mode) " +
                    "VALUES (1, 0, 'one', 'One', 1), (2, 0, 'two', 'Two', 0)"
            )
            insertStream(db, 1, "VIDEO_STREAM")
            insertStream(db, 2, "VIDEO_STREAM")
            db.execSQL(
                "INSERT INTO feed (stream_id, subscription_id, content_selection) " +
                    "VALUES (1, 1, 2), (2, 2, 1)"
            )
        }
        migrationHelper.runMigrationsAndValidate(
            TEST_DATABASE, 905, true, Migrations.MIGRATION_904_905
        ).use { db ->
            db.query("SELECT subscription_id, stream_url, seen_at FROM stream_notification_history").use {
                assertEquals(1, it.count)
                assertEquals(true, it.moveToFirst())
                assertEquals(1L, it.getLong(0))
                assertEquals("stream1", it.getString(1))
                assertEquals(true, it.getLong(2) > 0)
            }
            db.query("SELECT content_selection FROM feed ORDER BY stream_id").use {
                assertEquals(2, it.count)
                assertEquals(true, it.moveToFirst())
                assertEquals(2, it.getInt(0))
            }
        }
    }

    @Test
    fun addingArtistsLeavesExistingTopicSubscriptionsAlone() {
        migrationHelper.createDatabase(TEST_DATABASE, 903).use { db ->
            db.execSQL("INSERT INTO subscriptions (uid, service_id, url, name, notification_mode) " +
                "VALUES (1, 0, 'channel', 'Cartoons - Topic', 0)")
        }
        migrationHelper.runMigrationsAndValidate(TEST_DATABASE, 904, true, Migrations.MIGRATION_903_904).use { db ->
            db.query("SELECT name FROM subscriptions WHERE uid=1").use {
                assertEquals(true, it.moveToFirst())
                assertEquals("Cartoons - Topic", it.getString(0))
            }
            db.query("SELECT * FROM music_artists").use { assertEquals(0, it.count) }
        }
    }

    @Test
    fun migrationAddsContentSelectionsWithoutLosingExistingData() {
        migrationHelper.createDatabase(TEST_DATABASE, 901).use { database ->
            database.execSQL(
                "INSERT INTO subscriptions " +
                    "(uid, service_id, url, name, notification_mode) VALUES " +
                    "(1, 0, 'channel', 'Channel', 0)"
            )
            database.execSQL(
                "INSERT INTO feed_group " +
                    "(uid, name, icon_id, sort_order) VALUES (1, 'Group', 0, 0)"
            )
            database.execSQL(
                "INSERT INTO feed_group_subscription_join " +
                    "(group_id, subscription_id) VALUES (1, 1)"
            )

            insertStream(database, 1, "VIDEO_STREAM")
            insertStream(database, 2, "LIVE_STREAM")
            insertStream(database, 3, "POST_LIVE_STREAM")
            database.execSQL(
                "INSERT INTO feed (stream_id, subscription_id) VALUES " +
                    "(1, 1), (2, 1), (3, 1)"
            )
        }

        val database = migrationHelper.runMigrationsAndValidate(
            TEST_DATABASE,
            902,
            true,
            MIGRATION_901_902
        )

        database.query(
            "SELECT content_selection FROM feed_group WHERE uid = 1"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(7, cursor.getInt(0))
        }
        database.query(
            "SELECT content_selection_override FROM feed_group_subscription_join " +
                "WHERE group_id = 1 AND subscription_id = 1"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(true, cursor.isNull(0))
        }
        database.query(
            "SELECT stream_id, content_selection FROM feed ORDER BY stream_id"
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getLong(0))
            assertEquals(1, cursor.getInt(1))
            cursor.moveToNext()
            assertEquals(2, cursor.getLong(0))
            assertEquals(4, cursor.getInt(1))
            cursor.moveToNext()
            assertEquals(3, cursor.getLong(0))
            assertEquals(4, cursor.getInt(1))
        }
    }

    @Test
    fun allFeatures902KeepsSavedContentRules() {
        migrationHelper.createDatabase(TEST_DATABASE, 902).use { database ->
            database.execSQL(
                "INSERT INTO feed_group (uid, name, icon_id, sort_order, content_selection) " +
                    "VALUES (1, 'Shorts', 0, 0, 2)"
            )
        }

        migrationHelper.runMigrationsAndValidate(
            TEST_DATABASE, 903, true, MIGRATION_902_903
        ).use { database ->
            database.query("SELECT content_selection FROM feed_group WHERE uid = 1").use {
                assertEquals(true, it.moveToFirst())
                assertEquals(2, it.getInt(0))
            }
        }
    }

    @Test
    fun upstream902KeepsSavedPluginServices() {
        migrationHelper.createDatabase(TEST_DATABASE, 901).use { database ->
            database.execSQL(
                "CREATE TABLE plugin_services (service_id INTEGER NOT NULL PRIMARY KEY, " +
                    "plugin_id TEXT NOT NULL, name TEXT NOT NULL, repository_url TEXT NOT NULL)"
            )
            database.execSQL(
                "INSERT INTO plugin_services VALUES (100, 'test.plugin', 'Test Plugin', 'repo')"
            )
            database.execSQL(
                "INSERT INTO feed_group (uid, name, icon_id, sort_order) VALUES (1, 'Group', 0, 0)"
            )
            database.version = 902
        }

        migrationHelper.runMigrationsAndValidate(
            TEST_DATABASE, 903, true, MIGRATION_902_903
        ).use { database ->
            database.query("SELECT plugin_id FROM plugin_services WHERE service_id = 100").use {
                assertEquals(true, it.moveToFirst())
                assertEquals("test.plugin", it.getString(0))
            }
            database.query("SELECT content_selection FROM feed_group WHERE uid = 1").use {
                assertEquals(true, it.moveToFirst())
                assertEquals(7, it.getInt(0))
            }
        }
    }

    @Test
    fun completeRefreshRepairsMigratedAndPreviouslyCombinedShorts() {
        migrationHelper.createDatabase(TEST_DATABASE, 901).use { database ->
            database.execSQL(
                "INSERT INTO subscriptions " +
                    "(uid, service_id, url, name, notification_mode) " +
                    "VALUES (1, 0, 'channel', 'Channel', 0)"
            )
            database.execSQL(
                "INSERT INTO feed_group (uid, name, icon_id, sort_order) " +
                    "VALUES (1, 'Videos', 0, 0), (2, 'Shorts', 0, 1)"
            )
            database.execSQL(
                "INSERT INTO feed_group_subscription_join (group_id, subscription_id) " +
                    "VALUES (1, 1), (2, 1)"
            )
            insertStream(database, 1, "VIDEO_STREAM")
            database.execSQL("INSERT INTO feed (stream_id, subscription_id) VALUES (1, 1)")
        }
        migrationHelper.runMigrationsAndValidate(
            TEST_DATABASE, 910, true, MIGRATION_901_902, MIGRATION_902_903,
            Migrations.MIGRATION_903_904, Migrations.MIGRATION_904_905,
            Migrations.MIGRATION_905_906, Migrations.MIGRATION_906_907,
            Migrations.MIGRATION_907_908, Migrations.MIGRATION_908_909, Migrations.MIGRATION_909_910
        ).close()
        val database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            AppDatabase::class.java,
            TEST_DATABASE
        ).build()
        try {
            val sqlite = database.openHelper.writableDatabase
            sqlite.execSQL("UPDATE feed_group SET content_selection = 1 WHERE uid = 1")
            // An override must survive every refresh independently of the group's default.
            sqlite.execSQL(
                "UPDATE feed_group_subscription_join SET content_selection_override = 2 " +
                    "WHERE group_id = 2"
            )
            val manager = FeedDatabaseManager(database)
            val stream = StreamInfoItem(0, "stream1", "Short", StreamType.VIDEO_STREAM).apply {
                uploaderName = "Channel"
                duration = 60
                uploadDate = DateWrapper(OffsetDateTime.now())
            }
            val short = FeedStreamItem(stream, FeedContentSelection.SHORTS)
            fun assertShortOnly() {
                assertEquals(0, database.feedDAO().getAllStreamsForGroup(1).blockingGet(emptyList()).size)
                assertEquals(1, database.feedDAO().getAllStreamsForGroup(2).blockingGet(emptyList()).size)
                sqlite.query("SELECT content_selection FROM feed").use { cursor ->
                    assertEquals(true, cursor.moveToFirst())
                    assertEquals(2, cursor.getInt(0))
                }
            }
            manager.upsertAllWithContent(1, listOf(short))
            assertShortOnly()
            sqlite.execSQL("UPDATE feed SET content_selection = 3")
            repeat(2) {
                manager.upsertAllWithContent(1, listOf(short))
                assertShortOnly()
            }
            manager.upsertAllWithContent(
                1, listOf(short, FeedStreamItem(stream, FeedContentSelection.VIDEOS))
            )
            assertEquals(1, database.feedDAO().getAllStreamsForGroup(1).blockingGet(emptyList()).size)
            assertEquals(1, database.feedDAO().getAllStreamsForGroup(2).blockingGet(emptyList()).size)
            sqlite.query("SELECT content_selection FROM feed").use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(3, cursor.getInt(0))
            }
        } finally {
            database.close()
        }
    }

    private fun insertStream(
        database: androidx.sqlite.db.SupportSQLiteDatabase,
        id: Long,
        streamType: String
    ) {
        database.execSQL(
            "INSERT INTO streams " +
                "(uid, service_id, url, title, stream_type, duration, uploader, is_paid) " +
                "VALUES ($id, 0, 'stream$id', 'Stream $id', '$streamType', 60, " +
                "'Channel', 0)"
        )
    }

    companion object {
        private const val TEST_DATABASE = "feed-content-migration-test"
    }
}
