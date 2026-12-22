package org.schabi.newpipe.settings

import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.streams.io.SharpOutputStream
import org.schabi.newpipe.streams.io.StoredFileHelper
import org.schabi.newpipe.util.ZipHelper
import java.io.File
import java.io.IOException
import java.util.zip.ZipOutputStream

/** A one-way library transfer. Never copy LeadPipe's preferences or migrate the live file. */
object PipePipeBackup {
    @JvmStatic
    fun export(context: Context, destination: StoredFileHelper) {
        // Open Room first so even an empty library has a complete schema.
        val source = NewPipeDatabase.getInstance(context).openHelper.writableDatabase
        export(context, File(checkNotNull(source.path)), destination)
    }

    internal fun export(context: Context, source: File, destination: StoredFileHelper) {
        val copy = File.createTempFile("pipepipe-", ".db", context.cacheDir)
        try {
            // A restore must not swap the source file while it is attached.
            synchronized(NewPipeDatabase::class.java) {
                if (!source.isFile) throw IOException("Missing library")
                createCopy(context, source, copy)
            }

            if (!destination.existsAsFile() && !destination.create()) {
                throw IOException("Cannot create transfer file")
            }
            if (destination.length() > 0) destination.truncate()
            ZipOutputStream(SharpOutputStream(destination.stream).buffered()).use {
                ZipHelper.addFileToZip(it, copy.path, "newpipe.db")
            }
        } finally {
            SQLiteDatabase.deleteDatabase(copy)
        }
    }

    private fun createCopy(context: Context, source: File, copy: File) {
        val script = context.resources.openRawResource(R.raw.pipepipe_902)
            .bufferedReader().use { it.readText() }
        val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        SQLiteDatabase.openDatabase(copy.path, null, flags).use { db ->
            db.disableWriteAheadLogging()
            // One SQLite transaction sees a consistent source, including committed WAL pages.
            // All writes go to main (the disposable database). No rows pass through Java.
            db.execSQL("ATTACH DATABASE ? AS leadpipe", arrayOf(source.path))
            db.beginTransactionNonExclusive()
            try {
                for (statement in script.split(';')) {
                    if (statement.isNotBlank()) db.execSQL(statement.trim())
                }
                db.rawQuery("PRAGMA main.foreign_key_check", null).use {
                    if (it.moveToFirst()) throw IOException("Broken references in transfer")
                }
                if (DatabaseUtils.stringForQuery(db, "PRAGMA main.quick_check(1)", null) != "ok") {
                    throw IOException("Invalid transfer database")
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }
}
