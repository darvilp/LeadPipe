package org.schabi.newpipe.local.subscription

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ManageChannelsTest {
    @Test
    fun rotationRetainsBothDraftsAndOnlySaveCommitsThem() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = NewPipeDatabase.getInstance(context)
        val dao = db.subscriptionDAO()
        val label = "Manage fixture " + UUID.randomUUID()
        val id = dao.insert(SubscriptionEntity().apply {
            name = label
            url = "https://example.invalid/" + UUID.randomUUID()
        })
        fun settings() = dao.settingsForIds(listOf(id)).single()
        try {
            val original = settings()
            ActivityScenario.launch(ManageChannelsActivity::class.java).use { scenario ->
                scenario.onActivity {
                    val model = ViewModelProvider(it)[ChannelSettingsViewModel::class.java]
                    model.search = label
                    model.grid = true
                    model.draft.set(listOf(original), true, !original.alertsEnabled)
                    model.draft.set(listOf(original), false, false)
                    model.notifications = true
                }
                scenario.recreate()
                scenario.onActivity {
                    val model = ViewModelProvider(it)[ChannelSettingsViewModel::class.java]
                    assertEquals(label, model.search)
                    assertTrue(model.grid && model.notifications)
                    assertFalse(model.draft.refreshing(original))
                    assertEquals(!original.alertsEnabled, model.draft.checked(original, true))
                }
                assertEquals(original, settings())
                scenario.onActivity { ViewModelProvider(it)[ChannelSettingsViewModel::class.java].save() }
                val deadline = SystemClock.uptimeMillis() + 5000
                while (settings().refreshEnabled && SystemClock.uptimeMillis() < deadline) {
                    SystemClock.sleep(50)
                }
                assertFalse(settings().refreshEnabled)
                assertEquals(!original.alertsEnabled, settings().alertsEnabled)
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions WHERE uid = ?", arrayOf(id))
        }
    }
}
