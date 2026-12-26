package org.schabi.newpipe.sync.settings

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync

/** A separate WebSocket subprotocol. No preference values until both ends agree on scope. */
internal class SettingsExchange(
    private val context: Context,
    private val ownId: String,
    private val expected: String?,
    private val remotePin: () -> String,
    private val enabled: (String) -> Boolean,
    private val send: (JSONObject) -> Unit,
    private val complete: (String) -> Unit
) {
    private lateinit var store: SettingsStore
    private lateinit var grant: SettingsState
    private var keys = emptySet<String>()
    private var received = false
    private var acknowledged = false

    private fun open(id: String) {
        check(id != ownId && enabled(id))
        val peer = checkNotNull(SubscriptionSync.peer(context, id))
        check(peer.pin == remotePin())
        store = SettingsStore(context, peer)
        grant = store.state()
        check(grant.policy.mode != SettingsMode.OFF)
    }

    private fun offer() = JSONObject().put("t", "scope").put("id", ownId)
        .put("mode", grant.policy.mode.name).put("keys", JSONArray(grant.policy.keys))

    fun start() {
        open(requireNotNull(expected))
        send(offer())
    }

    fun accept(frame: JSONObject) {
        when (frame.getString("t")) {
            "scope" -> {
                check(keys.isEmpty())
                val id = frame.getString("id")
                if (expected == null) open(id) else check(id == expected)
                val mode = grant.policy.mode
                check(mode.accepts(SettingsMode.valueOf(frame.getString("mode")))) {
                    context.getString(R.string.sync_roles_mismatch)
                }
                keys = grant.policy.keys.intersect(frame.getJSONArray("keys").strings())
                check(keys.isNotEmpty()) { context.getString(R.string.sync_no_common) }
                if (expected == null) send(offer())
                if (mode.sends) {
                    val data = store.outgoing(grant.generation, keys)
                    check(enabled(id))
                    send(JSONObject().put("t", "values").put("data", data))
                }
            }
            "values" -> {
                check(keys.isNotEmpty() && grant.policy.mode.receives && !received && enabled(store.peer.id))
                store.receive(grant.generation, keys, frame.getJSONObject("data"))
                received = true
                send(JSONObject().put("t", "received"))
                finish()
            }
            "received" -> {
                check(keys.isNotEmpty() && grant.policy.mode.sends && !acknowledged)
                store.sent(grant.generation)
                acknowledged = true
                finish()
            }
            else -> error(context.getString(R.string.sync_peer_failed))
        }
    }

    private fun finish() {
        if ((!grant.policy.mode.receives || received) && (!grant.policy.mode.sends || acknowledged)) {
            complete(store.peer.id)
        }
    }
}
