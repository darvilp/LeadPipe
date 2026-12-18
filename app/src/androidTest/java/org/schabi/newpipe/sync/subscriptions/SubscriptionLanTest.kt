package org.schabi.newpipe.sync.subscriptions

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.subscription.SubscriptionItem
import java.io.File
import java.net.InetSocketAddress
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SubscriptionLanTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val loopback = InetSocketAddress("127.0.0.1", 0)
    private val messages = CopyOnWriteArrayList<String>()
    private val codes = CopyOnWriteArrayList<String>()

    private inner class Device(name: String) : AutoCloseable {
        private val key = "leadpipe-lan-test-" + UUID.randomUUID()
        private val directory = File(app.cacheDir, key).apply { mkdirs() }
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = directory
        }
        private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val dao = db.subscriptionDAO()
        val session: SyncSession
        val lan: SubscriptionLan

        init {
            SubscriptionSync.enable(context)
            session = SubscriptionSync.session(context)
            dao.subscribeLocally(SubscriptionEntity.from(SubscriptionItem(0, "https://www.youtube.com/@$name", name)))
            lan = SubscriptionLan(
                context, session, SubscriptionTls.load(key), {}, { messages.add(it) },
                { code, decide -> codes.add(code); decide(true) }, SubscriptionSyncStore(db), loopback
            )
            lan.start()
        }

        fun connectTo(peer: Device) {
            lan.connect(DiscoveredSubscriptionPeer(peer.session.deviceId, "test", "127.0.0.1", peer.lan.port, "test"))
        }

        override fun close() {
            lan.close()
            db.close()
            directory.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(key)
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (!condition() && System.nanoTime() < deadline) {
            Thread.sleep(25)
        }
        assertTrue("Timed out. LAN messages: $messages", condition())
    }

    @Test
    fun pairingRequiresMatchingCodesAndOneWaySyncDoesNotEcho() {
        Device("first").use { first ->
            Device("second").use { second ->
                await { second.lan.port > 0 && first.lan.port > 0 }
                second.lan.allowPairing()
                first.connectTo(second)
                await { messages.count { it.startsWith("Device paired") } == 2 }
                assertEquals(2, codes.size)
                assertEquals(codes.first(), codes.last())
                assertEquals(0, second.dao.peerOnlyCount())

                val peer = requireNotNull(SubscriptionSync.peer(first.context, second.session.deviceId))
                SubscriptionSync.savePeer(first.context, first.session, peer.copy(receive = false))
                first.connectTo(second)
                await { messages.count { it == "LAN subscription sync complete." } == 2 }
                assertEquals(0, first.dao.peerOnlyCount())
                assertEquals(1, second.dao.peerOnlyCount())
                assertEquals(listOf("second"), second.dao.localSubscriptions().map { it.name })

                SubscriptionSync.savePeer(first.context, first.session, peer)
                second.connectTo(first)
                await { messages.count { it == "LAN subscription sync complete." } == 4 }
                assertEquals(1, first.dao.peerOnlyCount())
                assertEquals(1, second.dao.peerOnlyCount())
                assertEquals(1, first.dao.memberIds(second.session.deviceId).size)
                assertEquals(1, second.dao.memberIds(first.session.deviceId).size)
            }
        }
    }
}
