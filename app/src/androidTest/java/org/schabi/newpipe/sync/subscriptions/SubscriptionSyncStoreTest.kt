package org.schabi.newpipe.sync.subscriptions

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.Migrations.MIGRATION_904_905
import org.schabi.newpipe.database.Migrations.MIGRATION_905_906
import org.schabi.newpipe.database.subscription.ChannelSettingsStore
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.database.subscription.SubscriptionMembership
import org.schabi.newpipe.extractor.subscription.SubscriptionItem
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class SubscriptionSyncStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val origin = "7240d611-efae-46ef-bf8e-d490724ed068"
    private val anotherOrigin = "15632b8d-ecd6-4149-97b3-f1504f24aa42"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java.canonicalName,
        FrameworkSQLiteOpenHelperFactory()
    )

    @After
    fun cleanup() {
        context.deleteDatabase("subscription-sync-migration-test.db")
    }

    @Test
    fun migrate905PreservesLocalMembership() {
        val name = "subscription-sync-migration-test.db"
        helper.createDatabase(name, 905).use {
            it.execSQL("INSERT INTO subscriptions (uid, service_id, url, name, notification_mode) "
                + "VALUES (1, 0, 'https://www.youtube.com/@local', 'Local', 1)")
            it.execSQL("INSERT INTO music_artists (service, channel, name) VALUES (0, 'topic', 'Artist')")
            it.execSQL("INSERT INTO stream_notification_history VALUES (1, 'video', 1234)")
        }
        helper.runMigrationsAndValidate(name, 906, true, MIGRATION_905_906).use { db ->
            db.query("SELECT * FROM music_artists WHERE name = 'Artist'").use { assertEquals(1, it.count) }
            db.query("SELECT * FROM stream_notification_history WHERE stream_url = 'video'").use {
                assertEquals(1, it.count)
            }
            db.query("SELECT subscription_id, origin FROM subscription_memberships").use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
                assertEquals(SubscriptionMembership.LOCAL, it.getString(1))
                assertFalse(it.moveToNext())
            }
        }
    }

    @Test
    fun experimental904PreservesPeerOnlySubscriptionsAndRevision() {
        val name = "subscription-sync-migration-test.db"
        // The experiment branched before the artist library was added in the regular 904.
        helper.createDatabase(name, 903).use { db ->
            db.execSQL(
                "CREATE TABLE subscription_memberships (subscription_id INTEGER NOT NULL, " +
                    "origin TEXT NOT NULL, PRIMARY KEY(subscription_id, origin), " +
                    "FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) ON DELETE CASCADE)"
            )
            db.execSQL("CREATE INDEX index_subscription_memberships_origin ON subscription_memberships(origin)")
            db.execSQL(
                "CREATE TABLE subscription_sync_revisions (origin TEXT NOT NULL PRIMARY KEY, " +
                    "revision INTEGER NOT NULL)"
            )
            db.execSQL("INSERT INTO subscriptions (uid, service_id, url, name, notification_mode) " +
                "VALUES (1, 0, 'https://www.youtube.com/@peer', 'Peer', 0)")
            db.execSQL("INSERT INTO subscription_memberships VALUES (1, ?)", arrayOf(origin))
            db.execSQL("INSERT INTO subscription_sync_revisions VALUES (?, 42)", arrayOf(origin))
            db.version = 904
        }
        helper.runMigrationsAndValidate(name, 906, true, MIGRATION_904_905, MIGRATION_905_906).use { db ->
            db.query("SELECT origin FROM subscription_memberships").use {
                assertEquals(1, it.count)
                assertTrue(it.moveToFirst())
                assertEquals(origin, it.getString(0))
            }
            db.query("SELECT revision FROM subscription_sync_revisions").use {
                assertTrue(it.moveToFirst())
                assertEquals(42, it.getInt(0))
            }
            db.query("SELECT * FROM music_artists").use { assertEquals(0, it.count) }
        }
    }

    @Test
    fun removalsAndPurgePreserveLocalAndOverlappingSubscriptions() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.subscriptionDAO()
            val store = SubscriptionSyncStore(db)
            val shared = channel("shared")
            val adopted = channel("adopted")
            val remote = channel("remote")
            val local = channel("local")
            val sharedId = dao.insert(SubscriptionEntity.from(SubscriptionItem(0, shared.url, shared.name)))
            val localId = dao.insert(SubscriptionEntity.from(SubscriptionItem(0, local.url, local.name)))
            dao.addMembership(SubscriptionMembership(sharedId, SubscriptionMembership.LOCAL))
            dao.addMembership(SubscriptionMembership(localId, SubscriptionMembership.LOCAL))

            assertTrue(store.apply(SubscriptionSnapshot(origin, 2, listOf(shared, remote, adopted))))
            assertTrue(store.apply(SubscriptionSnapshot(anotherOrigin, 1, listOf(remote))))
            assertFalse(store.apply(SubscriptionSnapshot(origin, 1, emptyList())))
            assertFalse(store.apply(SubscriptionSnapshot(origin, 2, emptyList())))
            assertEquals(setOf(shared.url, local.url), dao.localSubscriptions().map { it.url }.toSet())
            val remoteId = dao.exactId(0, remote.url)!!
            val adoptedId = dao.exactId(0, adopted.url)!!
            val paused = listOf(sharedId, remoteId, adoptedId)
            ChannelSettingsStore(db).save(paused.associateWith { false }, emptyMap())
            assertEquals(setOf(shared.url, local.url), dao.localSubscriptions().map { it.url }.toSet())
            dao.addMembership(SubscriptionMembership(adoptedId, SubscriptionMembership.LOCAL))

            assertTrue(store.apply(SubscriptionSnapshot(origin, 3, emptyList())))
            assertEquals(remoteId, dao.exactId(0, remote.url))
            assertEquals(sharedId, dao.exactId(0, shared.url))
            assertEquals(adoptedId, dao.exactId(0, adopted.url))
            assertTrue(dao.settingsForIds(paused).none { it.refreshEnabled })

            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO feed_group (uid, name, icon_id, sort_order) VALUES (1, 'Group', 0, 0)"
            )
            db.openHelper.writableDatabase.execSQL(
                "INSERT INTO feed_group_subscription_join (group_id, subscription_id) VALUES (1, ?)",
                arrayOf(remoteId)
            )
            assertEquals(1, store.purge())
            assertNull(dao.exactId(0, remote.url))
            assertEquals(-1L, dao.acceptedRevision(anotherOrigin))
            assertEquals(setOf(shared.url, adopted.url, local.url), dao.localSubscriptions().map { it.url }.toSet())
            db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM feed_group_subscription_join").use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
            }
            assertTrue(store.apply(SubscriptionSnapshot(anotherOrigin, 1, listOf(remote))))
            val readded = dao.exactId(0, remote.url)!!
            assertTrue(dao.settingsForIds(listOf(readded)).single().refreshEnabled)
            assertTrue(dao.settingsForIds(listOf(sharedId, adoptedId)).none { it.refreshEnabled })
        } finally {
            db.close()
        }
    }

    @Test
    fun purgeRejectsOlderNasFallbackAndInvalidatesPendingPull() {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "subscription-sync-test").toFile()
        val isolatedContext = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = directory
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.subscriptionDAO()
            val store = SubscriptionSyncStore(db)
            val removed = channel("removed")
            val kept = channel("kept")
            val revision7 = SubscriptionSnapshot(origin, 7, listOf(kept, removed))
            val revision8 = SubscriptionSnapshot(origin, 8, listOf(kept))

            SubscriptionSync.enable(isolatedContext)
            val pendingPull = SubscriptionSync.session(isolatedContext)
            assertTrue(SubscriptionSync.apply(isolatedContext, pendingPull, revision7, store = store))
            assertTrue(SubscriptionSync.apply(isolatedContext, pendingPull, revision8, store = store))
            assertNull(dao.exactId(0, removed.url))

            assertEquals(1, SubscriptionSync.purge(isolatedContext, store))
            assertEquals(0, SubscriptionSync.purge(isolatedContext, store))
            SubscriptionSync.enable(isolatedContext)
            val resumed = SubscriptionSync.session(isolatedContext)

            // Revision 8 is unavailable in the folder and the reader falls back to revision 7.
            assertFalse(SubscriptionSync.apply(isolatedContext, resumed, revision7, store = store))
            // Even the newest snapshot from a pull that started before the purge is stale.
            assertFalse(SubscriptionSync.apply(isolatedContext, pendingPull, revision8, store = store))
            assertFalse(SubscriptionSync.apply(isolatedContext, pendingPull, revision7.copy(revision = 9), store = store))
            assertNull(dao.exactId(0, kept.url))
            assertNull(dao.exactId(0, removed.url))

            assertTrue(SubscriptionSync.apply(isolatedContext, resumed, revision8, store = store))
            assertEquals(listOf(dao.exactId(0, kept.url)!!), dao.memberIds(origin))
            assertNull(dao.exactId(0, removed.url))
            assertFalse(SubscriptionSync.apply(isolatedContext, resumed, revision8, store = store))
        } finally {
            db.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun adoptingAndUnfollowingAChannelPreservesOtherOwnersAndMatchesExactUrls() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.subscriptionDAO()
            val store = SubscriptionSyncStore(db)
            val similar = channel("abcXdef")
            val adopted = channel("abc_def")
            val local = SubscriptionEntity.from(SubscriptionItem(0, similar.url, similar.name))
            assertTrue(dao.subscribeLocally(local))
            assertTrue(dao.getSubscription(0, adopted.url).isEmpty.blockingGet())
            assertTrue(store.apply(SubscriptionSnapshot(origin, 1, listOf(adopted))))
            val id = dao.exactId(0, adopted.url)!!
            assertEquals(id, dao.getSubscription(0, adopted.url).blockingGet()!!.uid)
            val copy = SubscriptionEntity.from(SubscriptionItem(0, adopted.url, adopted.name))
            assertTrue(dao.subscribeLocally(copy))
            assertFalse(dao.subscribeLocally(copy))
            assertEquals(id, copy.uid)
            assertFalse(dao.unsubscribeLocally(id))
            assertEquals(id, dao.exactId(0, adopted.url))
            assertTrue(dao.subscribeLocally(copy))
            assertEquals(0, store.purge())
            assertEquals(2, dao.localSubscriptions().size)
            assertTrue(dao.unsubscribeLocally(id))
            assertEquals(local.uid, dao.exactId(0, similar.url))
        } finally {
            db.close()
        }
    }

    @Test
    fun existingSyncPairKeepsItsDirectionWithoutGrantingPlaybackAccess() {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "legacy-pair").toFile()
        val isolated = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = directory
        }
        try {
            File(directory, "subscription-sync.json").writeText(
                """{"id":"$anotherOrigin","enabled":true,
                    "peers":{"$origin":{"pin":"test-key","send":false,"receive":true}}}"""
            )
            assertEquals(anotherOrigin, SubscriptionSync.deviceSession(isolated).deviceId)
            val peer = SubscriptionSync.pairedDevices(isolated).single()
            assertEquals(SubscriptionSharing.RECEIVE, peer.sharing)
            assertFalse(peer.allowRemote)
            SubscriptionSync.changePeer(isolated, peer, peer.copy(allowRemote = true))
            assertEquals(peer.copy(allowRemote = true), SubscriptionSync.peer(isolated, origin))
            assertTrue(SubscriptionSync.isEnabled(isolated))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun pairingWhileSyncIsOffDoesNotGrantAccessOrResurrectForgottenDevices() {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "pairing").toFile()
        val isolated = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = directory
        }
        try {
            val session = SubscriptionSync.deviceSession(isolated)
            val peer = SubscriptionPeer(origin, "test-key", false, false, "Living room", true)
            SubscriptionSync.addPair(isolated, session, peer)
            assertFalse(SubscriptionSync.isEnabled(isolated))
            assertTrue(runCatching { SubscriptionSync.session(isolated) }.isFailure)
            assertEquals(peer, SubscriptionSync.peer(isolated, origin))
            assertTrue(runCatching { SubscriptionSync.addPair(isolated, session, peer.copy(pin = "other")) }.isFailure)
            assertTrue(runCatching { SubscriptionSync.addPair(isolated, session, peer.copy(id = "other")) }.isFailure)
            SubscriptionSync.enable(isolated)
            assertEquals(session.deviceId, SubscriptionSync.session(isolated).deviceId)
            SubscriptionSync.pause(isolated)
            val blocked = peer.copy(allowRemote = false)
            SubscriptionSync.changePeer(isolated, peer, blocked)
            assertEquals(blocked, SubscriptionSync.peer(isolated, origin))
            SubscriptionSync.changePeer(isolated, blocked, null)
            assertTrue(runCatching { SubscriptionSync.changePeer(isolated, blocked, peer) }.isFailure)
            assertTrue(SubscriptionSync.pairedDevices(isolated).isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun pausePreservesDataAndRejectsLateOrUntrustedTransfers() {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "sync-pause").toFile()
        val isolated = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = directory
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val store = SubscriptionSyncStore(db)
            SubscriptionSync.enable(isolated)
            val session = SubscriptionSync.session(isolated)
            val peer = SubscriptionPeer(origin, "first", send = true, receive = true)
            SubscriptionSync.savePeer(isolated, session, peer)
            val first = SubscriptionSnapshot(origin, 1, listOf(channel("remote")))
            assertTrue(SubscriptionSync.apply(isolated, session, first, peer.pin, store))
            assertTrue(SubscriptionSync.outgoing(isolated, session, store).snapshot.channels.isEmpty())
            val next = SubscriptionSnapshot(origin, 2, emptyList())
            SubscriptionSync.pause(isolated)
            assertFalse(SubscriptionSync.isEnabled(isolated))
            SubscriptionSync.enable(isolated)
            assertFalse(SubscriptionSync.apply(isolated, session, next, store = store))
            val resumed = SubscriptionSync.session(isolated)
            assertEquals(peer, SubscriptionSync.peer(isolated, origin))
            assertTrue(runCatching { SubscriptionSync.apply(isolated, resumed, next, "wrong", store) }.isFailure)
            SubscriptionSync.savePeer(isolated, resumed, peer.copy(receive = false))
            assertTrue(runCatching { SubscriptionSync.apply(isolated, resumed, next, peer.pin, store) }.isFailure)
            SubscriptionSync.forgetPeer(isolated, resumed, origin)
            assertTrue(runCatching { SubscriptionSync.apply(isolated, resumed, next, peer.pin, store) }.isFailure)
            assertTrue(runCatching { store.purge(0) }.isFailure)
            assertEquals(1, db.subscriptionDAO().peerOnlyCount())
            assertEquals(1, store.purge(1))
        } finally {
            db.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun outgoingOmitsPluginsButRejectsAnIncompleteBuiltInList() {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "sync-outgoing").toFile()
        val isolated = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = directory
        }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.subscriptionDAO()
            val store = SubscriptionSyncStore(db)
            SubscriptionSync.enable(isolated)
            val session = SubscriptionSync.session(isolated)
            val item = channel("sample")
            dao.subscribeLocally(SubscriptionEntity.from(SubscriptionItem(0, item.url, item.name)))
            dao.subscribeLocally(SubscriptionEntity.from(SubscriptionItem(1, "plugin", "Plugin")))
            val first = SubscriptionSync.outgoing(isolated, session, store)
            assertEquals(1, first.skipped)
            assertEquals(listOf(item), first.snapshot.channels)
            val invalid = SubscriptionEntity.from(SubscriptionItem(0, "invalid", "Broken"))
            dao.subscribeLocally(invalid)
            assertTrue(runCatching { SubscriptionSync.outgoing(isolated, session, store) }.isFailure)
            dao.unsubscribeLocally(invalid.uid)
            val next = SubscriptionSync.outgoing(isolated, session, store)
            assertEquals(first.snapshot.revision + 1, next.snapshot.revision)
        } finally {
            db.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun migration908StartsWithoutVisibilityRestrictionsOrRemovalHistory() {
        val name = "subscription-sync-migration-test.db"
        helper.createDatabase(name, 908).use {
            it.execSQL("INSERT INTO subscriptions(uid,service_id,url,name,notification_mode) " +
                "VALUES(1,0,'https://www.youtube.com/@local','Local',1)")
        }
        helper.runMigrationsAndValidate(name, 909, true,
            org.schabi.newpipe.database.Migrations.MIGRATION_908_909).use { db ->
            for (table in listOf("subscription_mirror", "subscription_hidden", "subscription_versions")) {
                db.query("SELECT * FROM $table").use { assertEquals(0, it.count) }
            }
            db.query("SELECT notification_mode FROM subscriptions").use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
            }
        }
    }

    @Test
    fun strictPreviewIsReversibleAndKeepsPluginsAndLocalPreferences() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.subscriptionDAO()
            val store = SubscriptionSyncStore(db)
            val peer = SubscriptionPeer(origin, "pin", false, false).configure(SubscriptionSharing.RECEIVE, true)
            val local = channel("local")
            val remote = channel("remote")
            val item = SubscriptionEntity.from(SubscriptionItem(0, local.url, local.name))
            assertTrue(dao.subscribeLocally(item))
            dao.setNotificationMode(listOf(item.uid), 1)
            assertTrue(dao.subscribeLocally(SubscriptionEntity.from(SubscriptionItem(33, "plugin", "Local plugin"))))
            val transfer = SubscriptionTransfer(SubscriptionSnapshot(origin, 1, listOf(remote)))
            val preview = store.preview(transfer, peer)
            assertEquals(SubscriptionPreview(1, 1, 1, 1), preview)
            assertNull(dao.acceptedRevision(origin))
            assertNull(dao.mirror())
            assertNull(dao.exactId(0, remote.url))
            assertTrue(store.receive(transfer, peer, preview))
            assertEquals(setOf("plugin", remote.url), dao.getAll().blockingFirst().map { it.url }.toSet())
            assertFalse(dao.removeOnDevice(dao.exactId(0, remote.url)!!))
            assertTrue(store.localSubscriptions().any { it.uid == item.uid })
            dao.stopMirroring()
            assertTrue(dao.settingsForIds(listOf(item.uid)).single().alertsEnabled)
            assertTrue(dao.removeOnDevice(dao.exactId(0, remote.url)!!))
            assertTrue(store.apply(SubscriptionSnapshot(origin, 2, listOf(remote))))
            assertFalse(dao.visibleNow().any { it.url == remote.url })
            dao.show(0, remote.url)
            assertTrue(dao.visibleNow().any { it.url == remote.url })
        } finally {
            db.close()
        }
    }

    @Test
    fun sharedDeletionSurvivesOldSnapshotAndCopyDoesNotRemoveLocalSubscriptions() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val dao = db.subscriptionDAO()
            val store = SubscriptionSyncStore(db)
            val item = channel("common")
            val copy = SubscriptionPeer(origin, "pin", false, false).configure(SubscriptionSharing.COPY_IN)
            val first = SubscriptionSnapshot(origin, 1, listOf(item))
            assertTrue(store.receive(SubscriptionTransfer(first), copy))
            assertTrue(store.receive(SubscriptionTransfer(SubscriptionSnapshot(origin, 2, emptyList())), copy))
            assertEquals(item.url, dao.localSubscriptions().single().url)
            val shared = copy.configure(SubscriptionSharing.SHARED)
            fun incoming(revision: Long, version: Long) = SubscriptionTransfer(
                first.copy(revision = revision), "link", mapOf(item.key to version))
            assertTrue(store.receive(incoming(3, 1), shared))
            assertTrue(dao.removeOnDevice(dao.localSubscriptions().single().uid))
            assertTrue(store.receive(incoming(4, 1), shared))
            assertTrue(dao.visibleNow().isEmpty())
            assertEquals(2L, store.prepare(anotherOrigin, 1, origin, "link").transfer.versions[item.key])
            assertTrue(store.receive(incoming(5, 3), shared))
            assertEquals(item.url, dao.localSubscriptions().single().url)
        } finally {
            db.close()
        }
    }

    private fun channel(handle: String) = SnapshotChannel("youtube", "https://www.youtube.com/@$handle", handle)
}
