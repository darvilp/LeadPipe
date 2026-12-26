package org.schabi.newpipe

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LeadPipeUpdateInstallerTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun installerOnlySharesThePrivateUpdatesDirectoryForReading() {
        val directory = File(app.cacheDir, "updates").apply { mkdirs() }
        val file = File.createTempFile("test-", ".apk", directory)
        try {
            file.writeText("invalid archive")
            assertFalse(LeadPipeUpdate.verify(app, file, BuildConfig.VERSION_NAME))
            val intent = LeadPipeUpdate.installer(app, file)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals("application/vnd.android.package-archive", intent.type)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
            assertEquals("content", intent.data?.scheme)
            assertEquals("${app.packageName}.updates", intent.data?.authority)
            assertTrue(app.contentResolver.openInputStream(intent.data!!)!!.use { it.read() >= 0 })
            assertThrows(IllegalArgumentException::class.java) {
                LeadPipeUpdate.installer(app, File(app.cacheDir, "other.apk"))
            }
        } finally {
            file.delete()
        }
    }

    @Test fun installedApkHasReadableSignersButCannotUpdateItself() {
        val apk = File(app.applicationInfo.sourceDir)
        // GET_SIGNING_CERTIFICATES alone returns missing signers on Android TV 9 and Android 10.
        assertEquals(app.packageName, LeadPipeUpdate.signedArchive(app.packageManager, apk)?.packageName)
        assertFalse(LeadPipeUpdate.verify(app, apk, BuildConfig.VERSION_NAME))
    }
}
