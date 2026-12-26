package org.schabi.newpipe.settings

import android.content.Context
import android.content.SharedPreferences
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.schabi.newpipe.streams.io.StoredFileHelper
import us.shandian.giga.io.FileStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.ObjectOutputStream
import java.io.RandomAccessFile
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class DatabaseRestoreTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val temporaryFolder = TemporaryFolder(instrumentation.targetContext.cacheDir)
    private val preferences = instrumentation.targetContext.getSharedPreferences(
        "database-restore-test", Context.MODE_PRIVATE
    )

    @After
    fun clearPreferences() {
        preferences.edit().clear().commit()
    }

    private lateinit var files: NewPipeFileLocator
    private lateinit var manager: ContentSettingsManager
    private lateinit var original: ByteArray
    private lateinit var replacement: ByteArray

    @Before
    fun createDatabase() {
        files = NewPipeFileLocator(temporaryFolder.root)
        manager = ContentSettingsManager(files)
        assertTrue(manager.ensureDbDirectoryExists())
        // The fixture uses the exported Room v2 schema and contains one subscription.
        ZipInputStream(instrumentation.context.assets.open("newpipe-v2.zip")).use {
            assertEquals("newpipe.db", it.nextEntry.name)
            replacement = it.readBytes()
        }
        files.db.writeBytes(replacement)
        SQLiteDatabase.openDatabase(files.db.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("UPDATE subscriptions SET name = 'Local channel'")
        }
        original = files.db.readBytes()
        for (sidecar in listOf(files.dbWal, files.dbShm, files.dbJournal)) {
            sidecar.writeText(sidecar.name)
        }
    }

    @Test
    fun truncatedBackupPreservesTheDatabaseAndSidecars() {
        val archive = backup()
        // Leave the local entry header and only part of the uncompressed payload.
        RandomAccessFile(archive, "rw").use { it.setLength(4096) }

        assertThrows(IOException::class.java) { restore(storedFile(archive)) }
        assertOriginalFiles()
    }

    @Test
    fun backupWithoutADatabasePreservesTheOriginalFiles() {
        assertThrows(IOException::class.java) {
            restore(storedFile(backup(entryName = "preferences.json")))
        }
        assertOriginalFiles()
    }

    @Test
    fun invalidDatabaseInACompleteZipPreservesTheOriginalFiles() {
        assertInvalidDatabase(ByteArray(8192) { it.toByte() })
    }

    @Test
    fun truncatedDatabaseInACompleteZipPreservesTheOriginalFiles() {
        assertInvalidDatabase(replacement.copyOf(replacement.size / 2))
    }

    @Test
    fun emptyDatabaseInACompleteZipPreservesTheOriginalFiles() {
        assertInvalidDatabase(ByteArray(0))
    }

    @Test
    fun unsupportedVersionAndIncompatibleTablesPreserveTheOriginalFiles() {
        for (version in listOf(911, 910, 909, 908, 907, 9)) {
            val invalid = temporaryFolder.newFile()
            SQLiteDatabase.openOrCreateDatabase(invalid, null).use {
                it.execSQL("CREATE TABLE subscriptions(uid INTEGER PRIMARY KEY)")
                it.version = version
            }
            assertInvalidDatabase(invalid.readBytes())
        }
    }

    @Test
    fun wrongJsonCannotClearPreferences() {
        preferences.edit().putString("theme", "dark_theme").commit()
        for (json in listOf(
            """{"app_version":"0.29.3","subscriptions":[]}""",
            """{"theme":"light_theme","channel_tabs":["videos",1]}""",
            """{"last_used_preferences_version":"4"}""",
            """{"theme":false}""",
            """{"some_unrelated_key":true}""",
            """{}"""
        )) {
            val file = temporaryFolder.newFile().apply { writeText(json) }
            assertThrows(IOException::class.java) {
                manager.importSettingsOnly(preferences, storedFile(file))
            }
            assertEquals("dark_theme", preferences.getString("theme", null))
        }
    }

    @Test
    fun invalidOptionalSettingsCannotReplaceLibraryButCanBeSkipped() {
        val archive = backup(settings = """{"channel_tabs":[false]}""")
        preferences.edit().putString("theme", "dark_theme").commit()
        assertThrows(IOException::class.java) { restore(storedFile(archive), preferences) }
        assertOriginalFiles()
        restore(storedFile(archive))
        assertEquals("dark_theme", preferences.getString("theme", null))
    }

    @Test
    fun settingsOnlyHandlesStandaloneJsonAndPrefersJsonOverLegacyInZip() {
        val json = """{"theme":"dark_theme","channel_tabs":["videos","live"],"filter":true,"speed":1.5,"last_used_preferences_version":4,"expires":1700000000000}"""
        val standalone = temporaryFolder.newFile().apply { writeText(json) }
        for (file in listOf(standalone, backup(settings = json, legacy = byteArrayOf(1)))) {
            preferences.edit().clear().putString("theme", "light_theme").commit()
            manager.importSettingsOnly(preferences, storedFile(file))
            assertEquals("dark_theme", preferences.getString("theme", null))
            assertEquals(setOf("videos", "live"), preferences.getStringSet("channel_tabs", null))
            assertTrue(preferences.getBoolean("filter", false))
            assertEquals(1.5f, preferences.getFloat("speed", 0f), 0f)
            assertEquals(4, preferences.getInt("last_used_preferences_version", 0))
            assertEquals(1700000000000L, preferences.getLong("expires", 0))
            assertOriginalFiles()
        }
    }

    @Test
    fun failedReplacementRollsBackSettings() {
        preferences.edit().putString("theme", "dark_theme").commit()
        val archive = backup(settings = """{"theme":"light_theme"}""")
        manager.prepareRestore(instrumentation.targetContext, storedFile(archive)).use {
            // Remove only the staged DB to simulate a rename failure after validation.
            assertTrue(files.dbDir.listFiles()!!.single { file ->
                file.name.startsWith("restore-") && file.name.endsWith(".db")
            }.delete())
            assertThrows(IOException::class.java) { it.install(preferences) }
        }
        assertOriginalFiles()
        assertEquals("dark_theme", preferences.getString("theme", null))
    }

    @Test
    fun legacySettingsStillImportWithDatabase() {
        val bytes = ByteArrayOutputStream()
        ObjectOutputStream(bytes).use {
            it.writeObject(hashMapOf("theme" to "dark_theme", "channel_tabs" to hashSetOf("live")))
        }
        restore(storedFile(backup(legacy = bytes.toByteArray())), preferences)
        assertEquals("dark_theme", preferences.getString("theme", null))
        assertEquals(setOf("live"), preferences.getStringSet("channel_tabs", null))
    }

    private fun assertInvalidDatabase(bytes: ByteArray) {
        assertThrows(IOException::class.java) { restore(storedFile(backup(bytes))) }
        assertOriginalFiles()
    }

    private fun assertOriginalFiles() {
        assertArrayEquals(original, files.db.readBytes())
        for (sidecar in listOf(files.dbWal, files.dbShm, files.dbJournal)) {
            assertEquals(sidecar.name, sidecar.readText())
        }
    }

    @Test
    fun completedBackupReplacesTheDatabaseAndClearsTheSidecars() {
        restore(storedFile(backup()))

        assertFalse(files.dbWal.exists())
        assertFalse(files.dbShm.exists())
        assertFalse(files.dbJournal.exists())

        SQLiteDatabase.openDatabase(files.db.path, null, SQLiteDatabase.OPEN_READONLY).use {
            assertEquals(910, it.version)
            assertEquals("Restored channel", DatabaseUtils.stringForQuery(
                it, "SELECT name FROM subscriptions", null
            ))
        }
    }

    @Test
    fun nativeBackupKeepsLocalAndOnlinePlaylistsInTheirFolder() {
        restore(storedFile(backup()))
        SQLiteDatabase.openDatabase(files.db.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("INSERT INTO playlists VALUES(1, 'Local', NULL, 0)")
            it.execSQL("INSERT INTO remote_playlists VALUES(1, 0, 'Online', 'url', NULL, NULL, 2, 1)")
            it.execSQL("INSERT INTO playlist_folders VALUES(2, 'Shows')")
            it.execSQL("INSERT INTO playlist_folder_local VALUES(1, 2)")
            it.execSQL("INSERT INTO playlist_folder_remote VALUES(1, 2)")
        }
        val archive = exportLibrary()
        restore(storedFile(backup()))
        restore(storedFile(archive))
        SQLiteDatabase.openDatabase(files.db.path, null, SQLiteDatabase.OPEN_READONLY).use {
            assertEquals("Shows", DatabaseUtils.stringForQuery(it,
                "SELECT name FROM playlist_folders f JOIN playlist_folder_local l ON f.uid=l.folder " +
                    "JOIN playlist_folder_remote r ON f.uid=r.folder WHERE l.playlist=1 AND r.playlist=1",
                null))
        }
    }

    @Test
    fun nativeExportRestoresBothLiveDatesWithoutChangingTheUploadDate() {
        restore(storedFile(backup()))
        SQLiteDatabase.openDatabase(files.db.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("INSERT INTO streams(uid, service_id, url, title, stream_type, duration, " +
                "uploader, is_paid) VALUES(8, 0, 'live', 'Show', 'LIVE_STREAM', -1, 'Studio', 0)")
            it.execSQL("INSERT INTO feed(stream_id, subscription_id, content_selection, " +
                "live_first_seen, live_started_at) SELECT 8, uid, 4, 200, 100 FROM subscriptions")
            it.execSQL("INSERT INTO subscription_mirror VALUES('other-device')")
            it.execSQL("INSERT INTO subscription_hidden VALUES(0,'url','channel')")
            it.execSQL("INSERT INTO subscription_versions VALUES('other-device','youtube','url','library',2)")
        }
        val archive = exportLibrary()
        restore(storedFile(backup()))
        restore(storedFile(archive))
        SQLiteDatabase.openDatabase(files.db.path, null, SQLiteDatabase.OPEN_READONLY).use {
            assertEquals(910, it.version)
            for (table in listOf("subscription_mirror", "subscription_hidden", "subscription_versions")) {
                assertEquals(0L, DatabaseUtils.longForQuery(it, "SELECT COUNT(*) FROM $table", null))
            }
            assertEquals(1L, DatabaseUtils.longForQuery(it,
                "SELECT COUNT(*) FROM feed f JOIN streams s ON s.uid=f.stream_id " +
                    "WHERE live_first_seen=200 AND live_started_at=100 AND upload_date IS NULL",
                null))
        }
    }

    private fun exportLibrary() = temporaryFolder.newFile().also { archive ->
        manager.exportDatabase(preferences, StoredFileHelper(
            instrumentation.targetContext, null, Uri.fromFile(archive), null
        ))
    }

    private fun restore(file: StoredFileHelper, selected: SharedPreferences? = null) {
        manager.prepareRestore(instrumentation.targetContext, file).use { it.install(selected) }
    }

    private fun backup(
        bytes: ByteArray = replacement,
        entryName: String = "newpipe.db",
        settings: String? = null,
        legacy: ByteArray? = null
    ): File {
        val archive = temporaryFolder.newFile()
        ZipOutputStream(archive.outputStream()).use {
            it.setLevel(Deflater.NO_COMPRESSION)
            it.putNextEntry(ZipEntry(entryName))
            it.write(bytes)
            if (legacy != null) {
                it.putNextEntry(ZipEntry("newpipe.settings"))
                it.write(legacy)
            }
            if (settings != null) {
                it.putNextEntry(ZipEntry("preferences.json"))
                it.write(settings.toByteArray())
            }
        }
        return archive
    }

    private fun storedFile(file: File) =
        object : StoredFileHelper(null, file.name, "application/zip", null) {
            override fun getStream() = FileStream(file)
        }
}
