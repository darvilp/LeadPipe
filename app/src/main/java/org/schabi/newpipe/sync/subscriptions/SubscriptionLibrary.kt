package org.schabi.newpipe.sync.subscriptions

import org.json.JSONArray
import org.json.JSONObject

internal typealias ChannelKey = Pair<String, String>

/**
 * Each transition advances the channel's version. Odd means subscribed, even means removed.
 * Two devices making the same edit independently reach the same version. A stale snapshot can
 * never undo an observed edit. No wall clock or device priority is involved.
 */
internal object SubscriptionLibrary {
    fun observe(previous: Map<ChannelKey, Long>, present: Set<ChannelKey>): Map<ChannelKey, Long> {
        val result = previous.toMutableMap()
        for (key in previous.keys + present) {
            val old = previous[key] ?: 0L
            if ((old % 2L == 1L) != (key in present)) result[key] = Math.addExact(old, 1L)
        }
        return result
    }

    fun merge(local: Map<ChannelKey, Long>, other: Map<ChannelKey, Long>): Map<ChannelKey, Long> =
        local.toMutableMap().apply {
            for ((key, version) in other) put(key, maxOf(get(key) ?: 0L, version))
        }
}

internal data class SubscriptionTransfer(
    val snapshot: SubscriptionSnapshot,
    val library: String? = null,
    val versions: Map<ChannelKey, Long> = emptyMap()
) {
    fun write(frame: JSONObject) {
        frame.put("data", snapshot.encode())
        if (library == null) return
        val changes = JSONArray()
        for ((key, version) in versions) {
            if (version > 1) changes.put(JSONArray().put(key.first).put(key.second).put(version))
        }
        check(changes.length() <= SubscriptionSnapshot.MAX_CHANNELS &&
            changes.toString().toByteArray().size <= SubscriptionSnapshot.MAX_BYTES)
        frame.put("changes", changes)
    }

    companion object {
        fun read(frame: JSONObject, library: String?): SubscriptionTransfer {
            val snapshot = SubscriptionSnapshot.decode(frame.getString("data"))
            if (library == null) {
                require(!frame.has("changes"))
                return SubscriptionTransfer(snapshot)
            }
            val changes = frame.getJSONArray("changes")
            require(changes.length() <= SubscriptionSnapshot.MAX_CHANNELS &&
                changes.toString().toByteArray().size <= SubscriptionSnapshot.MAX_BYTES)
            val versions = snapshot.channels.associateTo(mutableMapOf()) { it.key to 1L }
            for (i in 0 until changes.length()) {
                val row = changes.getJSONArray(i)
                val service = row.getString(0)
                val key = service to SubscriptionSnapshot.canonicalUrl(service, row.getString(1))
                val value = row.get(2)
                require(value is Int || value is Long)
                val version = (value as Number).toLong()
                require(version in 2..Long.MAX_VALUE / 2 &&
                    versions[key] == (if (version % 2L == 1L) 1L else null))
                versions[key] = version
            }
            return SubscriptionTransfer(snapshot, library, versions)
        }
    }
}
