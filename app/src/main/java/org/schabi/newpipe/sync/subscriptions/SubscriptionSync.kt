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
internal data class OutgoingSubscriptions(
    val snapshot: SubscriptionSnapshot,
    val skipped: Int,
    val transfer: SubscriptionTransfer = SubscriptionTransfer(snapshot)
)
internal enum class SubscriptionSharing(val send: Boolean, val receive: Boolean) {
    COMBINE(true, true), SEND(true, false), RECEIVE(false, true), PAUSED(false, false),
    COPY_OUT(true, false), COPY_IN(false, true), SHARED(true, true)
}

internal data class SubscriptionPeer(
    val id: String,
    val pin: String,
    val send: Boolean,
    val receive: Boolean,
    val name: String = "",
    val allowRemote: Boolean = false,
    val automatic: Boolean = false,
    val strict: Boolean = false,
    val review: Boolean = false,
    val once: Boolean = false,
    val library: String? = null
) {
    val sharing get() = when {
        library != null -> SubscriptionSharing.SHARED
        once && send -> SubscriptionSharing.COPY_OUT
        once -> SubscriptionSharing.COPY_IN
        else -> SubscriptionSharing.entries.first { it.send == send && it.receive == receive }
    }

    fun withSharing(mode: SubscriptionSharing): SubscriptionPeer {
        if (mode == sharing) return this
        return copy(send = mode.send, receive = mode.receive, strict = false, review = false,
            once = mode == SubscriptionSharing.COPY_IN || mode == SubscriptionSharing.COPY_OUT,
            automatic = automatic && mode in listOf(SubscriptionSharing.COMBINE, SubscriptionSharing.RECEIVE,
                SubscriptionSharing.SEND, SubscriptionSharing.SHARED),
            library = if (mode == SubscriptionSharing.SHARED) UUID.randomUUID().toString() else null)
    }

    fun configure(mode: SubscriptionSharing, strictMirror: Boolean = false): SubscriptionPeer {
        require(!strictMirror || mode == SubscriptionSharing.RECEIVE)
        if (mode == sharing && strictMirror == strict) return this
        return withSharing(mode).copy(strict = strictMirror, review = mode.receive)
    }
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
        store: SubscriptionSyncStore = SubscriptionSyncStore(NewPipeDatabase.getInstance(context)),
        peer: SubscriptionPeer? = null,
        library: String? = null
    ): OutgoingSubscriptions = synchronized(changes) {
        val revision = synchronized(this) {
            val state = requireActive(context, session)
            if (peer != null) check(peer.send && this.peer(context, peer.id) == peer)
            Math.addExact(state.optLong("revision"), 1)
        }
        val outgoing = store.prepare(session.deviceId, revision, peer?.id, library)
        synchronized(this) {
            save(context, requireActive(context, session).put("revision", revision))
        }
        outgoing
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
            db.subscriptionDAO().clearSyncRules()
            db.subscriptionDAO().deleteAll()
            db.subscriptionDAO().allowAcceptedRevisionReplay()
        }
    }

    internal fun pause(context: Context) = synchronized(changes) { pauseLocked(context) }

    @Synchronized
    private fun pauseLocked(context: Context) {
        val state = settings(context)
        if (state.optBoolean("enabled")) {
            save(context, state.put("enabled", false))
            if (pairedDevices(context).any { it.strict }) NewPipeDatabase.getInstance(context).subscriptionDAO().stopMirroring()
        }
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
            peer.optString("name"), peer.optBoolean("remote"), peer.optBoolean("automatic"),
            peer.optBoolean("strict"), peer.optBoolean("review"), peer.optBoolean("once"),
            peer.optString("library").takeIf { it.isNotEmpty() })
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
            .put("name", peer.name).put("remote", peer.allowRemote)
            .put("automatic", peer.automatic).put("strict", peer.strict).put("review", peer.review)
            .put("once", peer.once).put("library", peer.library))
        save(context, state.put("peers", peers))
    }

    @Synchronized
    internal fun addPair(context: Context, session: SyncSession, peer: SubscriptionPeer) {
        check(peer.id != session.deviceId && this.peer(context, peer.id) == null && !knowsPin(context, peer.pin)) {
            "Device already paired."
        }
        savePeer(context, session, peer)
    }

    internal fun changePeer(context: Context, previous: SubscriptionPeer, next: SubscriptionPeer?) = synchronized(changes) {
        check(peer(context, previous.id) == previous) { "Pairing changed. Open the device again." }
        val session = deviceSession(context)
        if (next?.strict == true) check(pairedDevices(context).none { it.strict && it.id != next.id }) {
            "Turn off strict mirroring from the other device first."
        }
        if (next?.sharing != previous.sharing || next.strict != previous.strict) {
            pending(context, previous.id).delete()
            if (previous.strict || previous.library != null) {
                val dao = NewPipeDatabase.getInstance(context).subscriptionDAO()
                if (previous.strict && dao.mirror() == previous.id) dao.stopMirroring()
                if (previous.library != null) dao.forgetVersions(previous.id)
            }
        }
        if (next == null) forgetPeer(context, session, previous.id) else {
            require(next.id == previous.id && next.pin == previous.pin)
            savePeer(context, session, next)
        }
    }

    private fun pending(context: Context, id: String): AtomicFile {
        require(SubscriptionSnapshot.validOrigin(id))
        return AtomicFile(File(context.noBackupFilesDir, "subscription-preview-$id.json"))
    }

    internal fun hasPreview(context: Context, peer: SubscriptionPeer): Boolean =
        peer.review && pending(context, peer.id).baseFile.exists()

    internal fun receive(
        context: Context, session: SyncSession, peer: SubscriptionPeer,
        transfer: SubscriptionTransfer, store: SubscriptionSyncStore
    ) = synchronized(changes) {
        check(active(context, session, peer) && peer.receive && transfer.snapshot.origin == peer.id)
        check((peer.library != null) == (transfer.library != null))
        if (peer.review) {
            // A delayed transfer must not replace a newer review or get acknowledged as a copy.
            check(store.canReceive(transfer.snapshot)) { "Subscription list is out of date." }
            val previous = runCatching { staged(context, peer) }.getOrNull()
            check(previous == null || previous.snapshot.revision < transfer.snapshot.revision) {
                "A more recent subscription list is waiting for review."
            }
            val frame = JSONObject().put("library", transfer.library)
            transfer.write(frame)
            val file = pending(context, peer.id)
            val output = file.startWrite()
            try {
                output.write(frame.toString().toByteArray())
                file.finishWrite(output)
            } catch (failure: Exception) {
                file.failWrite(output)
                throw failure
            }
        } else {
            store.receive(transfer, peer)
        }
        Unit
    }

    @Synchronized
    private fun active(context: Context, session: SyncSession, peer: SubscriptionPeer) =
        activeSettings(context, session) != null && peer(context, peer.id) == peer

    private fun staged(context: Context, peer: SubscriptionPeer): SubscriptionTransfer? {
        if (!peer.review || peer(context, peer.id) != peer) return null
        val data = try {
            pending(context, peer.id).readFully()
        } catch (_: FileNotFoundException) {
            return null
        }
        val frame = JSONObject(data.toString(Charsets.UTF_8))
        val library = frame.optString("library").takeIf { it.isNotBlank() }
        check((peer.library != null) == (library != null))
        return SubscriptionTransfer.read(frame, library).also { check(it.snapshot.origin == peer.id) }
    }

    internal fun preview(context: Context, peer: SubscriptionPeer): SubscriptionPreview? = synchronized(changes) {
        staged(context, peer)?.let { SubscriptionSyncStore(NewPipeDatabase.getInstance(context)).preview(it, peer) }
    }

    internal fun approve(context: Context, peer: SubscriptionPeer, expected: SubscriptionPreview) = synchronized(changes) {
        val session = session(context)
        val transfer = checkNotNull(staged(context, peer))
        check(SubscriptionSyncStore(NewPipeDatabase.getInstance(context)).receive(transfer, peer, expected))
        val next = if (peer.once) peer.withSharing(SubscriptionSharing.PAUSED) else peer.copy(review = false)
        savePeer(context, session, next)
        pending(context, peer.id).delete()
    }

    internal fun sentCopy(context: Context, session: SyncSession, peer: SubscriptionPeer) = synchronized(changes) {
        check(active(context, session, peer) && peer.sharing == SubscriptionSharing.COPY_OUT)
        savePeer(context, session, peer.withSharing(SubscriptionSharing.PAUSED))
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
