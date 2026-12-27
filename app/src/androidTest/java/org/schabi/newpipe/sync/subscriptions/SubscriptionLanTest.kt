package org.schabi.newpipe.sync.subscriptions

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.system.ErrnoException
import android.system.OsConstants
import androidx.preference.PreferenceManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.subscription.SubscriptionItem
import org.schabi.newpipe.sync.settings.SettingsMode
import org.schabi.newpipe.sync.settings.SettingsPolicy
import org.schabi.newpipe.sync.settings.SettingsStore
import java.io.File
import java.net.ConnectException
import java.net.InetAddress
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

    private inner class Device(name: String, private val approve: Boolean = true) : AutoCloseable {
        private val key = "leadpipe-lan-test-" + UUID.randomUUID()
        private val directory = File(app.cacheDir, key).apply { mkdirs() }
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir(): File = directory
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
                app.getSharedPreferences(key, mode)
        }
        private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val dao = db.subscriptionDAO()
        val session: SyncSession
        var lan: SubscriptionLan

        init {
            session = SubscriptionSync.deviceSession(context)
            dao.subscribeLocally(SubscriptionEntity.from(SubscriptionItem(0, "https://www.youtube.com/@$name", name)))
            lan = open(pairing = true)
        }

        private fun open(pairing: Boolean) = SubscriptionLan(
            context, session, SubscriptionTls.load(key), {}, { messages.add(it) },
            { _, code, decide -> codes.add(code); decide(approve, true) }, SubscriptionSyncStore(db), loopback,
            pairingOnly = pairing
        ).also { it.start() }

        fun startSettings(policy: SettingsPolicy): SettingsStore {
            lan.close()
            val peer = SubscriptionSync.pairedDevices(context).single()
            val settings = SettingsStore(context, peer)
            settings.configure(policy)
            lan = SubscriptionLan(context, session, SubscriptionTls.load(key), {}, { messages.add(it) },
                { _, _, _ -> error("Settings cannot pair") }, bindAddress = loopback,
                settingsAccess = { it == peer.id }, onSettings = { messages.add("Transferred") })
            lan.start()
            return settings
        }

        fun startSync() {
            lan.close()
            SubscriptionSync.enable(context)
            lan = open(pairing = false)
        }

        fun connectTo(peer: Device, addresses: List<InetAddress> = listOf(loopback.address)) {
            lan.connect(DiscoveredSubscriptionPeer(peer.session.deviceId, "test", addresses, peer.lan.port, "test"))
        }

        override fun close() {
            lan.close()
            db.close()
            app.deleteSharedPreferences(key)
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
    fun pairingDistinguishesRefusedUnreachableAndBlockedConnections() {
        fun failure(errno: Int): Int {
            val error = ConnectException().apply { initCause(ErrnoException("connect", errno)) }
            return SubscriptionLan.pairingFailure(error)
        }
        assertEquals(R.string.device_connection_refused, failure(OsConstants.ECONNREFUSED))
        assertEquals(R.string.device_no_route, failure(OsConstants.ENETUNREACH))
        assertEquals(R.string.device_network_denied, failure(OsConstants.EACCES))
        assertEquals(R.string.device_secure_connection_failed,
            SubscriptionLan.pairingFailure(javax.net.ssl.SSLHandshakeException("test")))
    }

    @Test
    fun pairingTriesAnotherAdvertisedAddressAfterConnectionRefused() {
        Device("first").use { first ->
            Device("second").use { second ->
                await { first.lan.port > 0 && second.lan.port > 0 }
                second.lan.allowPairing()
                // The listener binds only to 127.0.0.1, so its port on .2 will refuse the connection.
                val refused = InetAddress.getByName("127.0.0.2")
                first.connectTo(second, listOf(refused))
                await { messages.contains(app.getString(R.string.device_connection_refused, "test")) }
                assertTrue(codes.isEmpty())
                first.connectTo(second, listOf(refused, loopback.address))
                await { messages.count { it.startsWith("Device paired") } == 2 }
                assertEquals(2, codes.size)
                assertEquals(codes.first(), codes.last())
            }
        }
    }

    @Test
    fun pairedSettingsTransferRequiresBothSelectionsAndKeepsSubscriptionsOff() {
        Device("source").use { source ->
            Device("target").use { target ->
                await { source.lan.port > 0 && target.lan.port > 0 }
                target.lan.allowPairing()
                source.connectTo(target)
                await { messages.count { it.startsWith("Device paired") } == 2 }
                val shorts = app.getString(R.string.filter_shorts_key)
                val ai = app.getString(R.string.exclude_ai_auto_queue_key)
                val local = PreferenceManager.getDefaultSharedPreferences(target.context)
                PreferenceManager.getDefaultSharedPreferences(source.context).edit()
                    .putBoolean(shorts, true).putBoolean(ai, true).commit()
                source.startSettings(SettingsPolicy(SettingsMode.SEND, setOf(shorts, ai)))
                val receiving = target.startSettings(SettingsPolicy(SettingsMode.RECEIVE, setOf(shorts)))
                await { source.lan.port > 0 && target.lan.port > 0 }
                // The receiver can request a mirror even with both subscription permissions off.
                target.connectTo(source)
                await { messages.count { it == "Transferred" } == 2 }
                assertTrue(local.all.isEmpty())
                assertEquals(setOf(shorts), receiving.review().proposed.keys)
                receiving.apply(receiving.review())
                assertTrue(local.getBoolean(shorts, false))
                assertTrue(!local.contains(ai))
                assertTrue(!SubscriptionSync.isEnabled(target.context))
                assertEquals(0, target.dao.peerOnlyCount())
            }
        }
    }

    @Test
    fun decliningOnOneDeviceLeavesBothUnpaired() {
        Device("first").use { first ->
            Device("second", approve = false).use { second ->
                await { second.lan.port > 0 && first.lan.port > 0 }
                second.lan.allowPairing()
                first.connectTo(second)
                await { messages.any { it == "Pairing declined." } }
                assertTrue(SubscriptionSync.pairedDevices(first.context).isEmpty())
                assertTrue(SubscriptionSync.pairedDevices(second.context).isEmpty())
            }
        }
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
                assertTrue(peer.allowRemote)
                assertEquals(SubscriptionSharing.PAUSED, peer.sharing)
                assertTrue(!SubscriptionSync.isEnabled(first.context))
                assertTrue(runCatching { first.connectTo(second) }.isFailure)
                val other = requireNotNull(SubscriptionSync.peer(second.context, first.session.deviceId))
                SubscriptionSync.changePeer(second.context, other, other.withSharing(SubscriptionSharing.COMBINE))
                SubscriptionSync.changePeer(first.context, peer, peer.withSharing(SubscriptionSharing.SEND))
                first.startSync()
                second.startSync()
                await { second.lan.port > 0 && first.lan.port > 0 }
                first.connectTo(second)
                await { messages.count { it == "LAN subscription sync complete." } == 2 }
                assertEquals(0, first.dao.peerOnlyCount())
                assertEquals(1, second.dao.peerOnlyCount())
                assertEquals(listOf("second"), second.dao.localSubscriptions().map { it.name })

                SubscriptionSync.savePeer(first.context, first.session, peer.withSharing(SubscriptionSharing.COMBINE))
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
