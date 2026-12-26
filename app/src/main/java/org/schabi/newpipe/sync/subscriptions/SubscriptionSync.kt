package org.schabi.newpipe.sync.subscriptions

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.preference.PreferenceManager
import org.json.JSONObject
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal data class SyncSession(val deviceId: String, val generation: Long)
internal data class OutgoingSubscriptions(val snapshot: SubscriptionSnapshot, val skipped: Int)
internal enum class SubscriptionSharing(val send: Boolean, val receive: Boolean) {
    COMBINE(true, true), SEND(true, false), RECEIVE(false, true), PAUSED(false, false)
}

internal data class SubscriptionPeer(
    val id: String,
    val pin: String,
    val send: Boolean,
    val receive: Boolean,
    val name: String = "",
    val allowRemote: Boolean = false
) {
    val sharing get() = SubscriptionSharing.entries.first { it.send == send && it.receive == receive }

    fun withSharing(mode: SubscriptionSharing) = copy(send = mode.send, receive = mode.receive)
}

object SubscriptionSync {
    // Serialize changes in the background. Short settings reads on the UI thread should
    // never wait for Room transactions or for encoding a large subscription list.
    private val changes = Any()
    private var generation = 0L

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "subscription-sync.json"))

    private fun settings(context: Context): JSONObject = try {
        JSONObject(file(context).readFully().toString(Charsets.UTF_8))
    } catch (_: FileNotFoundException) {
        JSONObject()
    }

    private fun save(context: Context, state: JSONObject) {
        val file = file(context)
        val output = file.startWrite()
        try {
            output.write(state.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (failure: Exception) {
            file.failWrite(output)
            throw failure
        }
    }

    @JvmStatic
    @Synchronized
    fun isEnabled(context: Context): Boolean = settings(context).optBoolean("enabled")

    @Synchronized
    internal fun enable(context: Context) {
        check(PreferenceManager.getDefaultSharedPreferences(context)
            .getString(context.getString(R.string.debug_sync_server_key), "").isNullOrBlank()) {
            "Clear the experimental database sync server before enabling subscription sync."
        }
        val state = settings(context)
        if (!state.has("id")) state.put("id", UUID.randomUUID().toString())
        save(context, state.put("enabled", true))
    }

    // Pairing and playback use the same install identity even when subscriptions are disabled.
    @Synchronized
    internal fun deviceSession(context: Context): SyncSession {
        val state = settings(context)
        if (!state.has("id")) save(context, state.put("id", UUID.randomUUID().toString()))
        return SyncSession(state.getString("id"), generation)
    }

    private fun deviceSettings(context: Context, session: SyncSession): JSONObject =
        settings(context).also {
            check(it.optString("id") == session.deviceId && session.generation == generation) {
                "Device settings changed. Try again."
            }
        }

    @Synchronized
    internal fun session(context: Context): SyncSession {
        val state = settings(context)
        check(state.optBoolean("enabled")) { "Subscription sync is disabled" }
        return SyncSession(state.getString("id"), generation)
    }

    private fun activeSettings(context: Context, session: SyncSession): JSONObject? =
        settings(context).takeIf {
            it.optBoolean("enabled") && session.generation == generation && it.optString("id") == session.deviceId
        }

    private fun requireActive(context: Context, session: SyncSession): JSONObject =
        checkNotNull(activeSettings(context, session)) { "Subscription sync was paused" }

    internal fun outgoing(
        context: Context,
        session: SyncSession,
        store: SubscriptionSyncStore = SubscriptionSyncStore(NewPipeDatabase.getInstance(context))
    ): OutgoingSubscriptions = synchronized(changes) {
        val revision = synchronized(this) {
            val state = requireActive(context, session)
            Math.addExact(state.optLong("revision"), 1)
        }
        val subscriptions = store.localSubscriptions()
        val supported = subscriptions.mapNotNull {
            val service = SubscriptionSnapshot.serviceKey(it.serviceId) ?: return@mapNotNull null
            // A missing item in a complete snapshot means "unsubscribe" at the receiver.
            // Only skip unsupported services, never silently publish a partial built-in list.
            val url = try {
                SubscriptionSnapshot.canonicalUrl(service, it.url)
            } catch (invalid: Exception) {
                throw IllegalStateException("Cannot sync ${it.name ?: service}. Check its channel URL.", invalid)
            }
            SnapshotChannel(service, url, it.name.orEmpty().ifBlank { url }.take(1024))
        }
        val snapshot = SubscriptionSnapshot(session.deviceId, revision, supported.distinctBy { it.key })
        check(snapshot.channels.size <= SubscriptionSnapshot.MAX_CHANNELS &&
            snapshot.encode().toByteArray(Charsets.UTF_8).size <= SubscriptionSnapshot.MAX_BYTES) {
            "Subscription snapshot is too large"
        }
        synchronized(this) {
            save(context, requireActive(context, session).put("revision", revision))
        }
        OutgoingSubscriptions(snapshot, subscriptions.size - supported.size)
    }

    internal fun apply(
        context: Context,
        session: SyncSession,
        snapshot: SubscriptionSnapshot,
        lanPin: String? = null,
        store: SubscriptionSyncStore? = null
    ): Boolean = synchronized(changes) {
        if (snapshot.origin == session.deviceId) return false
        synchronized(this) {
            if (activeSettings(context, session) == null) return false
            if (lanPin != null) {
                val peer = peer(context, snapshot.origin)
                check(peer?.pin == lanPin && peer.receive) { "Receiving is disabled for this peer" }
            }
        }
        (store ?: SubscriptionSyncStore(NewPipeDatabase.getInstance(context))).apply(snapshot)
    }

    internal fun purgeCount(context: Context): Int =
        NewPipeDatabase.getInstance(context).subscriptionDAO().peerOnlyCount()

    internal fun purge(
        context: Context,
        store: SubscriptionSyncStore? = null,
        confirmedCount: Int? = null
    ): Int = synchronized(changes) {
        pauseLocked(context)
        (store ?: SubscriptionSyncStore(NewPipeDatabase.getInstance(context))).purge(confirmedCount)
    }

    fun clearAll(context: Context) = synchronized(changes) {
        pauseLocked(context)
        val db = NewPipeDatabase.getInstance(context)
        db.runInTransaction {
            db.subscriptionDAO().deleteAll()
            db.subscriptionDAO().allowAcceptedRevisionReplay()
        }
    }

    internal fun pause(context: Context) = synchronized(changes) { pauseLocked(context) }

    @Synchronized
    private fun pauseLocked(context: Context) {
        val state = settings(context)
        if (state.optBoolean("enabled")) save(context, state.put("enabled", false))
        generation++
    }

    @Synchronized
    internal fun directory(context: Context): Uri? =
        settings(context).optString("directory").takeIf { it.isNotEmpty() }?.let(Uri::parse)

    @Synchronized
    internal fun setDirectory(context: Context, uri: Uri) =
        save(context, settings(context).put("directory", uri.toString()))

    private fun JSONObject.readPeer(id: String): SubscriptionPeer? {
        val peer = optJSONObject(id) ?: return null
        return SubscriptionPeer(id, peer.getString("pin"), peer.optBoolean("send"), peer.optBoolean("receive"),
            peer.optString("name"), peer.optBoolean("remote"))
    }

    @Synchronized
    internal fun peer(context: Context, id: String): SubscriptionPeer? =
        settings(context).optJSONObject("peers")?.readPeer(id)

    @Synchronized
    internal fun pairedDevices(context: Context): List<SubscriptionPeer> {
        val peers = settings(context).optJSONObject("peers") ?: return emptyList()
        return peers.keys().asSequence().mapNotNull { peers.readPeer(it) }.toList()
    }

    @Synchronized
    internal fun knowsPin(context: Context, pin: String): Boolean {
        val peers = settings(context).optJSONObject("peers") ?: return false
        return peers.keys().asSequence().any { peers.optJSONObject(it)?.optString("pin") == pin }
    }

    @Synchronized
    internal fun savePeer(context: Context, session: SyncSession, peer: SubscriptionPeer) {
        val state = deviceSettings(context, session)
        val peers = state.optJSONObject("peers") ?: JSONObject()
        val previous = peers.readPeer(peer.id)
        check(previous == null || previous.pin == peer.pin) { "Device key changed. Forget the pairing first." }
        peers.put(peer.id, JSONObject().put("pin", peer.pin).put("send", peer.send).put("receive", peer.receive)
            .put("name", peer.name).put("remote", peer.allowRemote))
        save(context, state.put("peers", peers))
    }

    @Synchronized
    internal fun addPair(context: Context, session: SyncSession, peer: SubscriptionPeer) {
        check(peer.id != session.deviceId && this.peer(context, peer.id) == null && !knowsPin(context, peer.pin)) {
            "Device already paired."
        }
        savePeer(context, session, peer)
    }

    @Synchronized
    internal fun changePeer(context: Context, previous: SubscriptionPeer, next: SubscriptionPeer?) {
        check(peer(context, previous.id) == previous) { "Pairing changed. Open the device again." }
        val session = deviceSession(context)
        if (next == null) forgetPeer(context, session, previous.id) else {
            require(next.id == previous.id && next.pin == previous.pin)
            savePeer(context, session, next)
        }
    }

    @Synchronized
    internal fun forgetPeer(context: Context, session: SyncSession, id: String) {
        val state = deviceSettings(context, session)
        val peers = state.optJSONObject("peers") ?: return
        peers.remove(id)
        save(context, state)
        org.schabi.newpipe.sync.settings.SettingsStore.forget(context, id)
    }
}
