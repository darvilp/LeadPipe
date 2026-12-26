package org.schabi.newpipe.sync.settings

import android.content.Context
import android.util.AtomicFile
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.subscriptions.SubscriptionPeer
import org.schabi.newpipe.sync.subscriptions.SubscriptionSnapshot
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync
import java.io.File
import java.util.UUID

internal data class SettingsPolicy(
    val mode: SettingsMode,
    val keys: Set<String>,
    val automatic: Boolean = false,
    val allowOverrides: Boolean = true
)

internal data class SettingsState(
    val policy: SettingsPolicy,
    val generation: String = UUID.randomUUID().toString(),
    val accepted: Snapshot = emptyMap(),
    val overrides: Set<String> = emptySet(),
    val clocks: Snapshot = emptyMap(),
    val pending: Snapshot = emptyMap(),
    val lastExchange: Long = 0
)

internal data class SettingsReview(
    val state: SettingsState,
    val before: Snapshot,
    val proposed: Snapshot,
    val overrides: Set<String>
) {
    val changes get() = proposed.filter { (key, value) ->
        key !in overrides && value.items != before[key]?.items
    }

    val canAutoApply get() = state.policy.automatic && !state.policy.mode.once &&
        proposed.isNotEmpty() && state.accepted.keys.containsAll(proposed.keys)
}

internal fun JSONArray.strings(): Set<String> {
    require(length() <= 10000)
    return (0 until length()).mapTo(linkedSetOf()) { get(it) as String }
}

internal fun Snapshot.encode(): JSONObject = JSONObject().also { result ->
    for ((key, value) in this) {
        result.put(key, JSONObject().put("items", JSONArray(value.items))
            .put("v", value.revision).put("members", JSONObject(value.members)))
    }
}

/** State is scoped to one pairing, excluded from backups and never read from network frames. */
internal class SettingsStore(val context: Context, val peer: SubscriptionPeer) {
    val registry = SettingsRegistry(context)
    private val preferences = PreferenceManager.getDefaultSharedPreferences(context)
    private val file = file(context, peer.id)
    private val ownId = SubscriptionSync.deviceSession(context).deviceId

    private fun checkPeer() {
        check(SubscriptionSync.peer(context, peer.id)?.pin == peer.pin) { "Pairing changed" }
    }

    private fun decode(json: JSONObject?, allowed: Set<String> = registry.all.keys): Snapshot {
        if (json == null) return emptyMap()
        val snapshot = mutableMapOf<String, SettingValue>()
        for (key in json.keys()) {
            val field = registry.all[key] ?: continue
            if (key !in allowed) continue
            val entry = json.getJSONObject(key)
            val values = entry.getJSONArray("items").strings()
            field.checkValue(values)
            val revision = entry.getLong("v")
            require(revision in 0..MAX_REVISION)
            val versions = entry.getJSONObject("members")
            require(versions.length() <= 20000)
            val members = versions.keys().asSequence().associateWith { id ->
                val n = versions.getLong(id)
                require(field.member != null && id.length == 44 && n in 1..MAX_REVISION)
                n
            }
            if (field.member != null && members.isNotEmpty()) {
                require(members.filterValues { it % 2L == 1L }.keys == values.mapTo(hashSetOf(), field.member))
            }
            snapshot[key] = SettingValue(values, revision, members)
        }
        return snapshot
    }

    private fun read(): SettingsState {
        checkPeer()
        val empty = SettingsState(SettingsPolicy(SettingsMode.OFF, registry.defaults))
        val json = try {
            JSONObject(file.readFully().toString(Charsets.UTF_8))
        } catch (_: java.io.FileNotFoundException) {
            return empty
        }
        check(json.getInt("version") == 1)
        if (json.getString("pin") != peer.pin) return empty
        val policy = SettingsPolicy(SettingsMode.valueOf(json.getString("role")),
            json.getJSONArray("keys").strings().intersect(registry.all.keys),
            json.getBoolean("auto"), json.getBoolean("local"))
        return SettingsState(policy, json.getString("generation"), decode(json.optJSONObject("accepted")),
            json.getJSONArray("overrides").strings(), decode(json.optJSONObject("clocks")),
            decode(json.optJSONObject("pending")), json.getLong("time"))
    }

    private fun save(state: SettingsState) {
        val data = JSONObject().put("version", 1).put("pin", peer.pin).put("generation", state.generation)
            .put("role", state.policy.mode.name).put("keys", JSONArray(state.policy.keys))
            .put("auto", state.policy.automatic).put("local", state.policy.allowOverrides)
            .put("accepted", state.accepted.encode()).put("overrides", JSONArray(state.overrides))
            .put("clocks", state.clocks.encode()).put("pending", state.pending.encode())
            .put("time", state.lastExchange).toString().toByteArray()
        synchronized(SubscriptionSync) {
            checkPeer()
            val out = file.startWrite()
            try {
                out.write(data)
                file.finishWrite(out)
            } catch (failure: Exception) {
                file.failWrite(out)
                throw failure
            }
        }
    }

    fun state(): SettingsState = synchronized(lock) { read() }

    fun configure(policy: SettingsPolicy, generation: String? = null): Unit = synchronized(lock) {
        val old = read()
        if (old.policy.mode != SettingsMode.OFF && generation != null) check(old.generation == generation)
        require(registry.all.keys.containsAll(policy.keys))
        require(!policy.automatic || !policy.mode.once)
        if (policy.mode == SettingsMode.RECEIVE) {
            for (other in SubscriptionSync.pairedDevices(context).filterNot { it.id == peer.id }) {
                val source = SettingsStore(context, other).read().policy
                check(source.mode != SettingsMode.RECEIVE || source.keys.intersect(policy.keys).isEmpty()) {
                    context.getString(R.string.sync_two_sources)
                }
            }
        }
        if (policy.mode != old.policy.mode) {
            save(SettingsState(policy))
        } else {
            val kept = old.policy.keys.intersect(policy.keys)
            save(old.copy(policy = policy, generation = UUID.randomUUID().toString(),
                accepted = old.accepted.filterKeys(kept::contains),
                clocks = old.clocks.filterKeys(kept::contains),
                overrides = if (policy.allowOverrides) old.overrides.intersect(kept) else emptySet(),
                pending = old.pending.filterKeys(kept::contains)))
        }
    }

    private fun observe(state: SettingsState, keys: Set<String>): Snapshot = keys.associateWith { key ->
        val f = registry.all.getValue(key)
        val items = f.read(preferences)
        f.checkValue(items)
        if (state.policy.mode == SettingsMode.SHARE) {
            SettingsMerge.observe(state.clocks[key], items, f.default, f.member)
        } else SettingValue(items)
    }

    fun outgoing(generation: String, keys: Set<String>): JSONObject = synchronized(lock) {
        val state = read()
        check(state.generation == generation && state.policy.mode.sends && state.policy.keys.containsAll(keys))
        val snapshot = observe(state, keys)
        if (state.policy.mode == SettingsMode.SHARE) save(state.copy(clocks = state.clocks + snapshot))
        snapshot.encode()
    }

    fun receive(generation: String, keys: Set<String>, frame: JSONObject) = synchronized(lock) {
        val state = read()
        check(state.generation == generation && state.policy.mode.receives && state.policy.keys.containsAll(keys))
        val data = decode(frame, keys)
        require(data.isNotEmpty() && data.keys == keys)
        if (state.policy.mode == SettingsMode.SHARE) {
            for ((key, value) in data) {
                val member = registry.all.getValue(key).member ?: continue
                require(value.items.all { member(it) in value.members })
            }
        }
        if (state.policy.mode == SettingsMode.COPY_FROM) check(state.pending.isEmpty())
        save(state.copy(pending = data, lastExchange = System.currentTimeMillis()))
    }

    fun sent(generation: String) = synchronized(lock) {
        val state = read()
        check(state.generation == generation && state.policy.mode.sends)
        val next = if (state.policy.mode == SettingsMode.COPY_TO) {
            SettingsState(state.policy.copy(mode = SettingsMode.OFF))
        } else state
        save(next.copy(lastExchange = System.currentTimeMillis()))
    }

    fun review(): SettingsReview = synchronized(lock) {
        val state = read()
        val current = observe(state, state.accepted.keys + state.pending.keys)
        val overrides = if (state.policy.mode == SettingsMode.RECEIVE && state.policy.allowOverrides) {
            SettingsMerge.overrides(state.accepted, current, state.overrides)
        } else emptySet()
        val proposed = if (state.policy.mode != SettingsMode.SHARE) state.pending
        else state.pending.mapValues { (key, incoming) ->
            SettingsMerge.combine(current.getValue(key), incoming, peer.id > ownId, registry.all.getValue(key).member)
        }
        SettingsReview(state, current, proposed, overrides)
    }

    fun apply(review: SettingsReview, reset: String? = null) = synchronized(lock) {
        check(review == this.review()) { context.getString(R.string.sync_preview_stale) }
        val state = review.state
        val updated: SettingsState
        val writes: Snapshot
        if (reset != null) {
            require(reset in review.overrides)
            writes = mapOf(reset to state.accepted.getValue(reset))
            updated = state.copy(overrides = review.overrides - reset)
        } else {
            check(review.proposed.isNotEmpty())
            writes = review.changes
            updated = if (state.policy.mode == SettingsMode.COPY_FROM) {
                SettingsState(state.policy.copy(mode = SettingsMode.OFF), lastExchange = state.lastExchange)
            } else state.copy(accepted = state.accepted + review.proposed, overrides = review.overrides,
                clocks = if (state.policy.mode == SettingsMode.SHARE) state.clocks + review.proposed else emptyMap(),
                pending = emptyMap())
        }
        val editor = preferences.edit()
        writes.forEach { (key, value) -> registry.all.getValue(key).write(editor, value.items) }
        synchronized(SubscriptionSync) {
            checkPeer()
            check(editor.commit())
            save(updated)
        }
        if (org.schabi.newpipe.player.music.MusicMode.AUTO_QUEUE_KEY in writes) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                org.schabi.newpipe.player.helper.PlayerHolder.getInstance().player?.onMusicAutoQueuePreferenceChanged()
            }
        }
        if (context.getString(R.string.content_country_key) in writes) {
            org.schabi.newpipe.extractor.NewPipe.setupLocalization(
                org.schabi.newpipe.util.Localization.getPreferredLocalization(context),
                org.schabi.newpipe.util.Localization.getPreferredContentCountry(context))
        }
    }

    companion object {
        private val lock = Any()
        private const val MAX_REVISION = 1_000_000_000L

        private fun file(context: Context, id: String): AtomicFile {
            require(SubscriptionSnapshot.validOrigin(id))
            return AtomicFile(File(context.noBackupFilesDir, "settings-sync-$id.json"))
        }

        fun forget(context: Context, id: String) = file(context, id).delete()
    }
}
