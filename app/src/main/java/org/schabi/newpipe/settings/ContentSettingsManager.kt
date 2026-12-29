package org.schabi.newpipe.settings

import android.content.Context
import android.content.SharedPreferences
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.streams.io.SharpInputStream
import org.schabi.newpipe.streams.io.SharpOutputStream
import org.schabi.newpipe.streams.io.StoredFileHelper
import org.schabi.newpipe.util.ZipHelper
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.IOException
import java.io.ObjectOutputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ContentSettingsManager(private val fileLocator: NewPipeFileLocator) {
    companion object {
        const val TAG = "ContentSetManager"
    }

    /**
     * Exports given [SharedPreferences] to the file in given outputPath.
     * It also creates the file.
     */
    @Throws(Exception::class)
    fun exportDatabase(preferences: SharedPreferences, file: StoredFileHelper) {
        file.create()
        ZipOutputStream(BufferedOutputStream(SharpOutputStream(file.stream)))
            .use { outZip ->
                ZipHelper.addFileToZip(outZip, fileLocator.db.path, "newpipe.db")

                try {
                    ObjectOutputStream(FileOutputStream(fileLocator.settings)).use { output ->
                        output.writeObject(preferences.all - NewPipeSettings.DEFAULTS_VERSION_KEY)
                        output.flush()
                    }
                } catch (e: IOException) {
                    Log.e(TAG, "Unable to exportDatabase", e)
                }

                // legacy format, kept so that older versions and NewPipe can still read it
                ZipHelper.addFileToZip(outZip, fileLocator.settings.path, "newpipe.settings")

                writePreferencesJson(preferences, FileOutputStream(fileLocator.settingsJson))
                ZipHelper.addFileToZip(outZip, fileLocator.settingsJson.path, "preferences.json")
            }
    }

    /** Exports only the given [SharedPreferences], as JSON (same as `preferences.json` in the full backup). */
    @Throws(Exception::class)
    fun exportSettingsOnly(preferences: SharedPreferences, file: StoredFileHelper) {
        file.create()
        writePreferencesJson(preferences, SharpOutputStream(file.stream))
    }

    /** Accept both standalone settings and the settings entry of a PipePipe/NewPipe backup. */
    @Throws(Exception::class)
    fun importSettingsOnly(preferences: SharedPreferences, file: StoredFileHelper) {
        val editor = if (ZipHelper.isValidZipFile(file)) {
            stageFiles(file, settingsOnly = true).use { it.settingsEditor(preferences) }
        } else {
            SharpInputStream(file.stream).use { jsonEditor(preferences, it) }
        }
        applySettings(preferences, editor) {}
    }

    fun resetSettings(preferences: SharedPreferences) {
        preferences.edit().clear().commit()
    }

    fun deleteSettingsFile() {
        fileLocator.settings.delete()
        fileLocator.settingsJson.delete()
    }

    /**
     * Tries to create database directory if it does not exist.
     *
     * @return Whether the directory exists afterwards.
     */
    fun ensureDbDirectoryExists(): Boolean {
        return fileLocator.dbDir.exists() || fileLocator.dbDir.mkdir()
    }

    /** Keep each import isolated from concurrent scheduled exports and the live database. */
    inner class StagedBackup internal constructor(internal val db: File) : Closeable {
        internal val json = File(db.path + ".json")
        internal val legacy = File(db.path + ".settings")

        fun hasSettings() = json.exists() || legacy.exists()

        internal fun settingsEditor(preferences: SharedPreferences): SharedPreferences.Editor {
            if (json.exists()) {
                return FileInputStream(json).use { jsonEditor(preferences, it) }
            }
            if (!legacy.exists()) throw IOException("Backup contains no settings")
            return FileInputStream(legacy).use { stream ->
                val entries = PreferencesObjectInputStream(stream).use { it.readObject() }
                settingsEditor(preferences, entries as? Map<*, *> ?: throw IOException("Invalid settings"))
            }
        }

        /** Validate the optional settings before closing Room or changing either live file. */
        fun install(preferences: SharedPreferences?) {
            if (preferences == null) {
                replaceDatabase()
            } else {
                applySettings(preferences, settingsEditor(preferences)) { replaceDatabase() }
            }
        }

        private fun replaceDatabase() {
            synchronized(NewPipeDatabase::class.java) {
                NewPipeDatabase.close()
                if (!db.renameTo(fileLocator.db)) {
                    throw IOException("Could not replace the database")
                }
                fileLocator.dbJournal.delete()
                fileLocator.dbWal.delete()
                fileLocator.dbShm.delete()
            }
        }

        override fun close() {
            json.delete()
            legacy.delete()
            SQLiteDatabase.deleteDatabase(db)
        }
    }

    private fun stageFiles(file: StoredFileHelper, settingsOnly: Boolean): StagedBackup {
        if (!ensureDbDirectoryExists()) throw IOException("Could not create databases directory")
        val backup = StagedBackup(File.createTempFile("restore-", ".db", fileLocator.dbDir))
        try {
            ZipInputStream(SharpInputStream(file.stream).buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val target = when (entry.name) {
                        "newpipe.db" -> if (settingsOnly) continue else backup.db
                        "preferences.json" -> backup.json
                        "newpipe.settings" -> backup.legacy
                        else -> continue
                    }
                    target.outputStream().use { zip.copyTo(it) }
                }
            }
            return backup
        } catch (e: Exception) {
            backup.close()
            throw e
        }
    }

    fun prepareRestore(context: Context, file: StoredFileHelper): StagedBackup {
        val backup = stageFiles(file, settingsOnly = false)
        try {
            val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            SQLiteDatabase.openDatabase(backup.db.path, null, flags).use { db ->
                val subscriptions = DatabaseUtils.queryNumEntries(
                    db, "sqlite_master", "type='table' AND name='subscriptions'"
                )
                if (subscriptions != 1L || db.version < 1 ||
                    DatabaseUtils.stringForQuery(db, "PRAGMA quick_check(1)", null) != "ok"
                ) {
                    throw IOException("Backup contains an invalid database")
                }
            }
            NewPipeDatabase.migrateBackup(context, backup.db.absolutePath)
            return backup
        } catch (e: Exception) {
            backup.close()
            throw IOException("Invalid or incompatible backup database", e)
        }
    }

    private fun writePreferencesJson(preferences: SharedPreferences, out: OutputStream) {
        out.buffered().use {
            JsonWriter.indent("").on(it).`object`(preferences.all - NewPipeSettings.DEFAULTS_VERSION_KEY).done()
        }
    }

    private fun jsonEditor(preferences: SharedPreferences, stream: InputStream) =
        settingsEditor(preferences, JsonParser.`object`().from(stream))

    private fun settingsEditor(
        preferences: SharedPreferences,
        entries: Map<*, *>
    ): SharedPreferences.Editor {
        // Both subscription exports and standalone settings are JSON objects. Legitimate
        // backups include the preferences version or keys shared with this installation.
        if (entries.containsKey("subscriptions") || entries.keys.none {
                it == "last_used_preferences_version" || it == "last_used_pipepipe_preferences_version" ||
                    it == "theme" || it is String && preferences.contains(it)
            }
        ) {
            throw IOException("Expected a settings export")
        }
        // These are read on startup, before the user could correct a wrong type in Settings.
        for ((key, value) in entries) {
            val valid = when (key) {
                "last_used_preferences_version", "last_used_pipepipe_preferences_version" -> value is Int
                "theme", "list_view_mode", "default_resolution" -> value is String
                "channel_tabs", "video_tabs_key" -> value is JsonArray || value is Set<*>
                else -> true
            }
            if (!valid) throw IOException("Invalid preference type for $key")
        }
        return replacementEditor(preferences, entries.filterKeys { it != NewPipeSettings.DEFAULTS_VERSION_KEY })
    }

    private fun replacementEditor(
        preferences: SharedPreferences,
        entries: Map<*, *>
    ): SharedPreferences.Editor {
        val editor = preferences.edit().clear()
        for ((key, value) in entries) {
            if (key !is String) throw IOException("Invalid preference key")
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Double -> editor.putFloat(key, value.toFloat())
                is String -> editor.putString(key, value)
                is JsonArray, is Set<*> -> {
                    val strings = (value as Collection<*>).map {
                        it as? String ?: throw IOException("Invalid string set for $key")
                    }
                    editor.putStringSet(key, strings.toSet())
                }
                else -> throw IOException("Invalid preference value for $key")
            }
        }
        return editor
    }

    private inline fun applySettings(
        preferences: SharedPreferences,
        editor: SharedPreferences.Editor,
        afterCommit: () -> Unit
    ) {
        // A failed commit can still change the in-memory preferences. Restore the old
        // values on a write error or failed rename, and never swap the DB on a write error.
        val original = preferences.all
        try {
            if (!editor.commit()) throw IOException("Unable to commit preferences")
            afterCommit()
        } catch (e: Exception) {
            replacementEditor(preferences, original).apply()
            throw e
        }
    }
}
