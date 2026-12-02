package org.schabi.newpipe.settings

import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.schabi.newpipe.streams.io.StoredFileHelper
import us.shandian.giga.io.FileStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class DatabaseRestoreTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val temporaryFolder = TemporaryFolder(instrumentation.targetContext.cacheDir)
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

        assertThrows(IOException::class.java) { manager.extractDb(storedFile(archive)) }
        assertOriginalFiles()
    }

    @Test
    fun backupWithoutADatabasePreservesTheOriginalFiles() {
        assertFalse(manager.extractDb(storedFile(backup(entryName = "preferences.json"))))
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

    private fun assertInvalidDatabase(bytes: ByteArray) {
        assertThrows(IOException::class.java) { manager.extractDb(storedFile(backup(bytes))) }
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
        assertTrue(manager.extractDb(storedFile(backup())))

        assertArrayEquals(replacement, files.db.readBytes())
        assertFalse(files.dbWal.exists())
        assertFalse(files.dbShm.exists())
        assertFalse(files.dbJournal.exists())

        SQLiteDatabase.openDatabase(files.db.path, null, SQLiteDatabase.OPEN_READONLY).use {
            assertEquals(2, it.version)
            assertEquals("Restored channel", DatabaseUtils.stringForQuery(
                it, "SELECT name FROM subscriptions", null
            ))
        }
    }

    private fun backup(bytes: ByteArray = replacement, entryName: String = "newpipe.db"): File {
        val archive = temporaryFolder.newFile("backup.zip")
        ZipOutputStream(archive.outputStream()).use {
            it.setLevel(Deflater.NO_COMPRESSION)
            it.putNextEntry(ZipEntry(entryName))
            it.write(bytes)
        }
        return archive
    }

    private fun storedFile(file: File) =
        object : StoredFileHelper(null, file.name, "application/zip", null) {
            override fun getStream() = FileStream(file)
        }
}
