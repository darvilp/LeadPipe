package org.schabi.newpipe.local.subscription.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.FileProvider
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.local.subscription.FeedGroupIcon
import java.util.UUID
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SubscriptionExportProviderTest {
    @Test fun exportedDocumentIsTruncatedAndReadableAtCompletion() {
        export(FeedGroupEntity.GROUP_ALL_ID)
    }

    @Test fun groupExportIncludesOnlyMembersEvenWithoutFeedItems() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = NewPipeDatabase.getInstance(context)
        val group = db.feedGroupDAO().insert(FeedGroupEntity(0L, "Test group", FeedGroupIcon.ALL))
        val channels = List(2) { UUID.randomUUID().toString() }
        val ids = channels.map { label ->
            db.subscriptionDAO().insert(SubscriptionEntity().apply {
                name = label
                url = "https://example.invalid/$label"
                serviceId = 0
            })
        }
        try {
            db.feedGroupDAO().updateSubscriptionsForGroup(group, listOf(ids.first()))
            assertEquals(listOf(channels.first()), export(group))
        } finally {
            db.feedGroupDAO().delete(group)
            ids.forEach { db.openHelper.writableDatabase.execSQL("DELETE FROM subscriptions WHERE uid = ?", arrayOf(it)) }
        }
    }

    private fun export(group: Long): List<String> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("subscriptions", ".json", context.cacheDir)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".provider", file)
        val finished = CompletableFuture<List<String>>()
        val broadcasts = LocalBroadcastManager.getInstance(context)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                try {
                    val items = context.contentResolver.openInputStream(uri)!!.use {
                        ImportExportJsonHelper.readFrom(it, null)
                    }
                    assertTrue(file.readText().trimEnd().endsWith("}"))
                    finished.complete(items.map { it.name })
                } catch (error: Exception) {
                    finished.completeExceptionally(error)
                }
            }
        }
        try {
            file.writeText("obsolete".repeat(131072))
            broadcasts.registerReceiver(
                receiver, IntentFilter(SubscriptionsExportService.EXPORT_COMPLETE_ACTION)
            )
            context.startService(Intent(context, SubscriptionsExportService::class.java)
                .putExtra(SubscriptionsExportService.KEY_FILE_PATH, uri)
                .putExtra(SubscriptionsExportService.KEY_GROUP_ID, group))
            return finished.get(30, TimeUnit.SECONDS)
        } finally {
            broadcasts.unregisterReceiver(receiver)
            file.delete()
        }
    }
}
