package org.schabi.newpipe.cast

import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import org.schabi.newpipe.player.RepeatMode
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.QueueSnapshot
import java.net.URI

/** Only portable entries cross the network. Pagination cursors and library IDs belong to one device. */
internal object CastQueueCodec {
    const val MAX_BYTES = 2 * 1024 * 1024
    // The envelope escapes the embedded JSON string.
    const val MAX_FRAME = 2 * MAX_BYTES + 1024
    private const val MAX_ITEMS = 5000

    class UnsupportedService : IllegalArgumentException()

    fun encode(queue: QueueSnapshot, pluginId: (Int) -> String?): String {
        require(queue.entries.size in 1..MAX_ITEMS)
        val slots = queue.entries.mapIndexed { i, item -> item.uuid to i }.toMap()
        val entries = queue.entries.mapIndexed { index, item ->
            val fields = QueueSnapshot.encodeEntry(item).toMutableMap()
            fields["id"] = index.toString()
            pluginId(item.serviceId)?.let { fields["plugin"] = it }
            fields["thumbnail"] = item.thumbnailUrl?.takeIf(::webUrl)
            fields["uploaderUrl"] = item.uploaderUrl?.takeIf(::webUrl)
            require(webUrl(item.url))
            fields
        }
        val json = JsonWriter.string(mapOf(
            "items" to entries, "index" to slots.getValue(requireNotNull(queue.selectedId)),
            "position" to queue.positionMs, "repeat" to queue.repeatMode, "music" to queue.musicMode,
            "order" to queue.originalOrder?.map { slots.getValue(it) },
            "automatic" to (queue.automaticTailId == queue.entries.last().uuid)
        ))
        require(json.toByteArray().size <= MAX_BYTES)
        return json
    }

    fun decode(json: String, service: (Int, String?) -> Int?): QueueSnapshot {
        require(json.length <= MAX_BYTES && json.toByteArray().size <= MAX_BYTES)
        val root = JsonParser.`object`().from(json)
        val items = root.getArray("items")
        require(items.size in 1..MAX_ITEMS)
        val entries = items.mapIndexed { i, value ->
            val entry = value as JsonObject
            require(entry["id"] == i.toString())
            val item = requireNotNull(QueueSnapshot.decodeEntry(entry))
            require(webUrl(item.url))
            val localService = service(item.serviceId, entry.getString("plugin")) ?: throw UnsupportedService()
            item.copy(uuid = PlayerMediaItem.newUuid(), serviceId = localService,
                thumbnailUrl = item.thumbnailUrl?.takeIf(::webUrl),
                uploaderUrl = item.uploaderUrl?.takeIf(::webUrl))
        }
        val selection = entries[root["index"] as Int]
        val position = (root["position"] as Number).toLong()
        val repeat = root["repeat"] as Int
        require(position >= 0 && repeat in RepeatMode.entries.indices)
        val order = root["order"]?.let {
            val indices = it as List<*>
            require(indices.size == entries.size && indices.toSet().size == entries.size)
            indices.map { slot -> entries[slot as Int].uuid }
        }
        val tail = if (root["automatic"] as Boolean) entries.last().uuid else null
        return QueueSnapshot(entries, selection.uuid, position, repeat, order, tail, root["music"] as Boolean)
    }

    private fun webUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        (uri.scheme == "https" || uri.scheme == "http") && uri.host != null && uri.userInfo == null
    }.getOrDefault(false)
}
