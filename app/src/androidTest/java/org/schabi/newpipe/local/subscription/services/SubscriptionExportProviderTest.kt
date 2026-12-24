package org.schabi.newpipe.local.subscription.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.FileProvider
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SubscriptionExportProviderTest {
    @Test fun exportedDocumentIsTruncatedAndReadableAtCompletion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("subscriptions", ".json", context.cacheDir)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".provider", file)
        val finished = CompletableFuture<Boolean>()
        val broadcasts = LocalBroadcastManager.getInstance(context)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                try {
                    context.contentResolver.openInputStream(uri)!!.use {
                        ImportExportJsonHelper.readFrom(it, null)
                    }
                    finished.complete(file.readText().trimEnd().endsWith("}"))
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
                .putExtra(SubscriptionsExportService.KEY_FILE_PATH, uri))
            assertTrue(finished.get(15, TimeUnit.SECONDS))
        } finally {
            broadcasts.unregisterReceiver(receiver)
            file.delete()
        }
    }
}
