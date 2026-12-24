package org.schabi.newpipe.util.dearrow

import androidx.preference.PreferenceManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R

@RunWith(AndroidJUnit4::class)
class DeArrowSettingsTest {
    @Test fun repeatedChangesInvalidateCachedSettingsAfterGc() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val enabled = context.getString(R.string.dearrow_enable_key)
        val titles = context.getString(R.string.dearrow_replace_titles_key)
        val original = prefs.all
        try {
            instrumentation.runOnMainSync { DeArrowSettings.read(context) }
            for (value in listOf(false, true, false)) {
                System.gc()
                instrumentation.runOnMainSync {
                    prefs.edit().putBoolean(enabled, true).putBoolean(titles, value).apply()
                    assertEquals(value, DeArrowSettings.read(context).replaceTitles)
                    prefs.edit().putBoolean(enabled, false).apply()
                    assertEquals(DeArrowConfig.DISABLED, DeArrowSettings.read(context))
                }
            }
        } finally {
            instrumentation.runOnMainSync {
                val edit = prefs.edit()
                for (key in listOf(enabled, titles)) {
                    if (original.containsKey(key)) edit.putBoolean(key, original[key] as Boolean)
                    else edit.remove(key)
                }
                edit.apply()
            }
        }
    }
}
