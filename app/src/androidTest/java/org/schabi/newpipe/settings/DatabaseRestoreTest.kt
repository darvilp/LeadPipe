package org.schabi.newpipe.settings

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
import java.util.zip.ZipOutputStream

class DatabaseRestoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()
    private lateinit var files: NewPipeFileLocator
    private lateinit var manager: ContentSettingsManager
    private val original = "original database".toByteArray()
    private val replacement = ByteArray(8192) { it.toByte() }

    @Before
    fun createDatabase() {
        files = NewPipeFileLocator(temporaryFolder.root)
        manager = ContentSettingsManager(files)
        assertTrue(manager.ensureDbDirectoryExists())
        files.db.writeBytes(original)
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
        assertFalse(manager.extractDb(storedFile(backup("preferences.json"))))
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
    }

    private fun backup(entryName: String = "newpipe.db"): File {
        val archive = temporaryFolder.newFile("backup.zip")
        ZipOutputStream(archive.outputStream()).use {
            it.setLevel(Deflater.NO_COMPRESSION)
            it.putNextEntry(ZipEntry(entryName))
            it.write(replacement)
        }
        return archive
    }

    private fun storedFile(file: File) =
        object : StoredFileHelper(null, file.name, "application/zip", null) {
            override fun getStream() = FileStream(file)
        }
}
