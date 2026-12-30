package org.schabi.newpipe.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import org.schabi.newpipe.streams.io.StoredFileHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.R
import org.schabi.newpipe.util.DeviceUtils
import java.io.File

class SettingsDefaultsTest {
    @Test
    fun defaultsRunOnInstallUpgradeRestoreAndResetOnly() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val prefs = app.getSharedPreferences("defaults-test", Context.MODE_PRIVATE)
        val context = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
                if (name == packageName + "_preferences") prefs else super.getSharedPreferences(name, mode)
        }
        val endpoint = context.getString(R.string.youtube_player_client_key)
        val history = context.getString(R.string.enable_watch_history_key)
        val audio = context.getString(R.string.require_audio_focus_key)
        val rotation = context.getString(R.string.rotation_controls_fullscreen_key)
        val marker = NewPipeSettings.DEFAULTS_VERSION_KEY
        val files = NewPipeFileLocator(File(app.cacheDir, "defaults-test"))
        val manager = ContentSettingsManager(files)
        fun start() = instrumentation.runOnMainSync { NewPipeSettings.initSettings(context) }
        try {
            prefs.edit().clear().putBoolean("acra.test", true).commit()
            start()
            assertEquals(NewPipeSettings.DEFAULTS_VERSION, prefs.getInt(marker, 0))
            assertEquals("mweb", prefs.getString(endpoint, null))
            val metadata = context.getString(R.string.downloads_embed_metadata_key)
            assertTrue(prefs.getBoolean(metadata, false))
            prefs.edit().putBoolean(metadata, false).commit()
            for (selected in listOf("tv_samsung", "visionos")) {
                prefs.edit().remove("leadpipe_mweb_default_applied").putString(endpoint, selected).commit()
                start()
                assertEquals(if (selected == "visionos") "mweb" else selected, prefs.getString(endpoint, null))
            }
            prefs.edit().putString(endpoint, "visionos").commit()
            start()
            assertEquals("visionos", prefs.getString(endpoint, null))
            assertFalse(prefs.getBoolean(metadata, true))
            assertEquals(!DeviceUtils.isTablet(context), prefs.getBoolean(rotation, false))
            assertTrue(prefs.getBoolean(history, false))
            assertTrue(prefs.getBoolean(audio, false))

            prefs.edit().putBoolean(history, false).remove(audio).commit()
            start()
            assertFalse(prefs.contains(audio)) // A second XML pass would recreate this key.
            prefs.edit().putInt(marker, 0).commit()
            start()
            assertTrue(prefs.getBoolean(audio, false))
            assertFalse(prefs.getBoolean(history, true))

            files.dbDir.mkdirs()
            files.settingsJson.writeText("""{"$marker":1,"$history":false}""")
            manager.importSettingsOnly(prefs, StoredFileHelper(app, null, Uri.fromFile(files.settingsJson), null))
            assertFalse(prefs.contains(marker))
            start()
            assertTrue(prefs.getBoolean(audio, false))
            assertFalse(prefs.getBoolean(history, true))

            manager.resetSettings(prefs)
            start()
            assertTrue(prefs.getBoolean(history, false))
        } finally {
            prefs.edit().clear().commit()
            files.settingsJson.delete()
        }
    }
}
