package org.schabi.newpipe

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.KeyEvent
import android.widget.Button
import android.widget.TextView
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.settings.UpdateSettingsFragment
import org.schabi.newpipe.util.DeviceUtils
import java.util.concurrent.TimeUnit

class ReleaseChannelUiTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val saved = LeadPipeChannels.prefs(app)
    private val version = BuildConfig.VERSION_NAME
    private val next = version.substringAfterLast('.').toInt() + 1

    private fun fixture(number: Int, preview: Boolean): String {
        val tag = "5.7.1.$number"
        val abi = android.os.Build.SUPPORTED_ABIS.first()
        return """{"tag_name":"leadpipe/v$tag","draft":false,"prerelease":$preview,
            "body":"Test notes\n<!-- leadpipe-room: 909 -->",
            "assets":[{"name":"LeadPipe-$tag-123456abc-20261226T010203Z-$abi.apk","state":"uploaded"}]}"""
    }

    @Test fun selectionPersistsAndManualChecksRemainAvailableAfterSkipping() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val enabled = app.getString(R.string.update_app_key)
        val oldFlag = prefs.getBoolean(enabled, false).takeIf { prefs.contains(enabled) }
        val original = saved.all
        val downloader = DownloaderImpl.getInstance()
        val stable = fixture(next - 2, false)
        val releases = "[${fixture(next, true)},$stable,${fixture(next - 1, true)}]"
        try {
            // Exercise both GitHub response shapes without depending on live releases.
            DownloaderImpl.init(OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                if (request.url.host != "api.github.com") return@addInterceptor chain.proceed(request)
                val json = if (request.url.encodedPath.endsWith("/latest")) stable else releases
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                    .message("OK").body(json.toResponseBody()).build()
            })
            saved.edit { clear() }
            prefs.edit { putBoolean(enabled, true) }
            checkScreen("5.7.1.$next") {
                assertTrue(LeadPipeChannels.experimental(app))
                assertTrue(it.findViewById<Button>(R.id.action).isShown)
                assertTrue(it.findViewById<Button>(R.id.releases).isShown)
                it.findViewById<Button>(R.id.skip).performClick()
            }
            assertFalse(LeadPipeChannels.shouldAlert(app, "5.7.1.$next"))
            assertTrue(LeadPipeChannels.shouldAlert(app, "5.7.1.${next + 1}"))
            checkScreen("5.7.1.$next") { it.findViewById<Button>(R.id.remind).performClick() }
            assertFalse(LeadPipeChannels.shouldAlert(app, "5.7.1.${next + 1}"))
            prefs.edit { putBoolean(enabled, false) }
            LeadPipeChannels.select(app, false)
            checkScreen(app.getString(R.string.lp_wait_stable)) {
                assertFalse(it.findViewById<Button>(R.id.action).isShown)
            }
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity {
                    val fragment = UpdateSettingsFragment()
                    it.supportFragmentManager.beginTransaction().replace(R.id.settings_fragment_holder, fragment).commitNow()
                    val choice = fragment.preferenceScreen.getPreference(0)
                    assertEquals(app.getString(R.string.lp_release_channel), choice.title)
                    assertTrue(choice.summary.toString().contains(app.getString(R.string.lp_stable)))
                    choice.performClick()
                }
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                instrumentation.waitForIdleSync()
                if (DeviceUtils.isTv(app)) {
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
                } else {
                    tapExperimental()
                }
                instrumentation.waitForIdleSync()
                assertTrue("Experimental was not selected", LeadPipeChannels.experimental(app))
                scenario.recreate()
                assertTrue(LeadPipeChannels.experimental(app))
            }
        } finally {
            DownloaderImpl::class.java.getDeclaredField("instance").apply {
                isAccessible = true
                set(null, downloader)
            }
            prefs.edit { if (oldFlag == null) remove(enabled) else putBoolean(enabled, oldFlag) }
            saved.edit {
                clear()
                original.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> putBoolean(key, value)
                        is String -> putString(key, value)
                        is Long -> putLong(key, value)
                    }
                }
            }
        }
    }

    private fun tapExperimental() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(30)
        val label = app.getString(R.string.lp_experimental_description)
        while (SystemClock.elapsedRealtime() < deadline) {
            val row = ui.rootInActiveWindow?.findAccessibilityNodeInfosByText(app.getString(R.string.lp_experimental))
                ?.firstOrNull { it.packageName == app.packageName && it.text?.toString() == label && it.isVisibleToUser }
            if (row != null) {
                val bounds = Rect()
                row.getBoundsInScreen(bounds)
                val down = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                        bounds.exactCenterX(), bounds.exactCenterY(), 0)
                    event.source = InputDevice.SOURCE_TOUCHSCREEN
                    try {
                        assertTrue(ui.injectInputEvent(event, true))
                    } finally {
                        event.recycle()
                    }
                }
                return
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("Channel dialog did not show the Experimental option")
    }

    private fun checkScreen(expected: String, verify: (LeadPipeUpdateActivity) -> Unit) {
        ActivityScenario.launch(LeadPipeUpdateActivity::class.java).use { scenario ->
            val deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(45)
            var status = ""
            while (SystemClock.elapsedRealtime() < deadline) {
                scenario.onActivity { status = it.findViewById<TextView>(R.id.status).text.toString() }
                if (status.contains(expected)) break
                SystemClock.sleep(100)
            }
            assertTrue("Expected $expected, got $status", status.contains(expected))
            scenario.onActivity { verify(it) }
        }
    }
}
