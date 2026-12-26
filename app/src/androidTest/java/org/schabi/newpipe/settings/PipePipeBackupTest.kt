package org.schabi.newpipe.settings

import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.streams.io.StoredFileHelper
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class PipePipeBackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val folder = TemporaryFolder(context.cacheDir)

    private fun export(source: File, output: File) {
        PipePipeBackup.export(context, source, StoredFileHelper(context, null, Uri.fromFile(output), null))
    }

    private fun SQLiteDatabase.value(query: String) =
        DatabaseUtils.stringForQuery(this, query, null)

    @Test
    fun exportsCommittedWalRowsInUpstreamSchemaAndLeavesSourceIntact() {
        val source = File(folder.root, "live.db")
        val zip = folder.newFile("library.zip")
        val copy = folder.newFile("transfer.db")
        val room = Room.databaseBuilder(context, AppDatabase::class.java, source.path)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING).build()
        try {
            val db = room.openHelper.writableDatabase
            db.execSQL("INSERT INTO subscriptions(uid, service_id, url, name, notification_mode) " +
                "VALUES(7, 0, 'channel', 'Studio', 1)")
            db.execSQL("INSERT INTO subscription_memberships VALUES(7, 'device')")
            db.execSQL("INSERT INTO feed_refresh_pauses VALUES(7)")
            db.execSQL("INSERT INTO feed_group VALUES(6, 'Science', 2, 1, 3)")
            db.execSQL("INSERT INTO feed_group_subscription_join VALUES(6, 7, 2)")
            db.execSQL("INSERT INTO music_artists VALUES(0, 'artist', 'Artist', 1)")
            db.execSQL("INSERT INTO plugin_services VALUES(123, 'plugin', 'Service', 'url')")
            db.execSQL("INSERT INTO streams(uid, service_id, url, title, stream_type, duration, " +
                "uploader, is_paid) VALUES(8, 0, 'video', 'Clip', 'VIDEO_STREAM', 90, 'Studio', 0)")
            db.execSQL("INSERT INTO streams(uid, service_id, url, title, stream_type, duration, " +
                "uploader, is_paid) VALUES(9, 0, 'live', 'Show', 'LIVE_STREAM', -1, 'Studio', 0)")
            db.execSQL("INSERT INTO feed(stream_id, subscription_id, content_selection, " +
                "live_first_seen, live_started_at) VALUES(8, 7, 2, NULL, NULL), (9, 7, 4, 90, 50)")
            db.execSQL("INSERT INTO feed_last_updated VALUES(7, 100)")
            db.execSQL("INSERT INTO playlists VALUES(2, 'Saved', NULL, 4)")
            db.execSQL("INSERT INTO playlist_stream_join VALUES(2, 8, 0), (2, 8, 1)")
            db.execSQL("INSERT INTO remote_playlists VALUES(1, 0, 'Album', 'album', NULL, NULL, 3, 5)")
            db.execSQL("INSERT INTO playlist_folders VALUES(1, 'Courses')")
            db.execSQL("INSERT INTO playlist_folder_local VALUES(2, 1)")
            db.execSQL("INSERT INTO playlist_folder_remote VALUES(1, 1)")
            db.execSQL("INSERT INTO search_history VALUES(100, 0, 'music', 1)")
            db.execSQL("INSERT INTO stream_history VALUES(8, 100, 3)")
            db.execSQL("INSERT INTO stream_state VALUES(8, 12345)")
            assertTrue(File(source.path + "-wal").length() > 0)

            export(source, zip)
            assertEquals(910, db.version)
            db.query("SELECT live_first_seen, live_started_at FROM feed WHERE stream_id=9").use {
                assertTrue(it.moveToFirst())
                assertEquals(90, it.getInt(0))
                assertEquals(50, it.getInt(1))
            }
            db.query("SELECT content_selection_override FROM feed_group_subscription_join").use {
                assertTrue(it.moveToFirst())
                assertEquals(2, it.getInt(0))
            }
            db.query("SELECT subscription_id FROM feed_refresh_pauses").use {
                assertTrue(it.moveToFirst())
                assertEquals(7, it.getInt(0))
            }
        } finally {
            room.close()
        }

        ZipFile(zip).use { archive ->
            assertEquals(1, archive.size())
            archive.getInputStream(archive.getEntry("newpipe.db")).use { input ->
                copy.outputStream().use { input.copyTo(it) }
            }
        }
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(902, db.version)
            assertEquals("0", db.value("SELECT count(*) FROM sqlite_master WHERE name LIKE 'playlist_folder%'"))
            assertEquals("0", db.value("SELECT count(*) FROM sqlite_master WHERE name IN " +
                "('subscription_mirror','subscription_hidden','subscription_versions')"))
            assertEquals("41a9e2fdef19bd3f3837a5e326aa01e6",
                db.value("SELECT identity_hash FROM room_master_table WHERE id=42"))
            assertEquals("ok", db.value("PRAGMA integrity_check"))
            db.rawQuery("PRAGMA foreign_key_check", null).use { assertFalse(it.moveToFirst()) }
            for ((table, count) in mapOf("feed" to 2, "feed_group" to 4, "feed_group_subscription_join" to 2)) {
                db.rawQuery("PRAGMA table_info($table)", null).use { assertEquals(count, it.count) }
            }
            assertEquals("0", db.value("SELECT count(*) FROM sqlite_master WHERE name IN " +
                "('music_artists','feed_refresh_pauses','subscription_memberships')"))
            assertEquals("Studio", db.value("SELECT name FROM subscriptions WHERE uid=7 AND notification_mode=1"))
            assertEquals("7", db.value("SELECT subscription_id FROM feed_group_subscription_join WHERE group_id=6"))
            assertEquals("7", db.value("SELECT subscription_id FROM feed WHERE stream_id=9"))
            assertEquals("1", db.value("SELECT upload_date IS NULL FROM streams WHERE uid=9"))
            assertEquals("plugin", db.value("SELECT plugin_id FROM plugin_services"))
            assertEquals("2", db.value("SELECT count(*) FROM playlist_stream_join WHERE stream_id=8"))
            assertEquals("3", db.value("SELECT display_index FROM remote_playlists"))
            assertEquals("music", db.value("SELECT search FROM search_history"))
            assertEquals("3", db.value("SELECT repeat_count FROM stream_history"))
            assertEquals("12345", db.value("SELECT progress_time FROM stream_state"))
        }
        NewPipeDatabase.migrateBackup(context, copy.path)
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(910, db.version)
            assertEquals("7", db.value("SELECT content_selection FROM feed_group"))
            assertEquals("100", db.value("SELECT live_first_seen FROM feed WHERE stream_id=9"))
            assertEquals("1", db.value("SELECT live_started_at IS NULL FROM feed WHERE stream_id=9"))
        }
    }

    @Test
    fun invalidReferencesFailBeforeOverwritingDestination() {
        val source = File(folder.root, "broken.db")
        val zip = folder.newFile("existing.zip").apply { writeText("keep this file") }
        val room = Room.databaseBuilder(context, AppDatabase::class.java, source.path).build()
        try {
            room.openHelper.writableDatabase
        } finally {
            room.close()
        }
        SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.setForeignKeyConstraintsEnabled(false)
            it.execSQL("INSERT INTO feed_refresh_pauses VALUES(12)")
            it.execSQL("INSERT INTO stream_state VALUES(99, 1000)")
        }
        assertThrows(IOException::class.java) { export(source, zip) }
        assertEquals("keep this file", zip.readText())
    }
}
