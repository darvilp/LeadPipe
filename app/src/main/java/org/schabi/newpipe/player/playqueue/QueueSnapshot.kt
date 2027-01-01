package org.schabi.newpipe.player.playqueue

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonParserException
import com.grack.nanojson.JsonWriter
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.RepeatMode
import org.schabi.newpipe.player.mediaitem.ItemKeys
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

internal data class QueueSnapshot(
    val entries: List<PlayerMediaItem>,
    val selectedId: String?,
    val positionMs: Long,
    val repeatMode: Int,
    val originalOrder: List<String>?,
    val automaticTailId: String?,
    val musicMode: Boolean = false,
    val musicSections: List<MusicSection> = emptyList(),
    val playlistResumes: Map<String, Long> = emptyMap(),
) {
    companion object {
        private const val VERSION = 1
        val EMPTY = QueueSnapshot(emptyList(), null, 0, 0, null, null)

        fun decode(json: String, readPosition: (String) -> Long? = { null }): QueueSnapshot? {
            val root = try {
                JsonParser.`object`().from(json)
            } catch (_: JsonParserException) {
                return null
            }
            if (root.getInt("version") != VERSION) return null
            val encoded = root["entries"] as? JsonArray ?: return null
            if (encoded.isEmpty()) return EMPTY

            val entries = encoded.map { (it as? JsonObject)?.let(::decodeEntry) ?: return null }
            val ids = entries.mapTo(HashSet()) { it.uuid }
            val selected = root.getString("selected")
            val position = root.getLong("positionMs", -1)
            val repeat = root.getInt("repeat", -1)
            if (ids.size != entries.size || selected !in ids || position < 0 ||
                repeat !in RepeatMode.entries.indices
            ) return null

            val order = root["originalOrder"]?.let { raw ->
                val original = (raw as? JsonArray)?.map { it as? String ?: return null }
                    ?: return null
                if (original.size != ids.size || original.toSet() != ids) return null
                original
            }
            val tail = root.getString("automaticTail")
            if (tail != null && tail != entries.last().uuid) return null
            val sections = if (root.has("musicSections")) {
                (root["musicSections"] as? JsonArray)?.map { value ->
                    val obj = value as? JsonObject ?: return null
                    val end = obj.getInt("end", -1)
                    val original = obj.getInt("originalEnd", -1)
                    if (end !in 0..entries.size || original !in 0..entries.size ||
                        order == null && end != original
                    ) return null
                    val progress = AllMusicProgress.decode(obj) ?: return null
                    MusicSection(end, original, progress, obj["shuffle"] as? Boolean)
                } ?: return null
            } else {
                // .62 and .63 stored one continuation at the very end of the queue.
                val legacy = (root["allMusic"] as? JsonObject)?.let(AllMusicProgress::decode)
                listOfNotNull(legacy?.let { MusicSection(entries.size, entries.size, it, null) })
            }
            val resumes = (root["playlistResumes"] as? JsonObject)?.let { saved ->
                entries.mapNotNull { item ->
                    val ms = saved.getLong(item.uuid, 0)
                    if (ms > 0 && ms / 1000 < item.duration) item.uuid to ms else null
                }.toMap()
            }.orEmpty()
            val latest = root.getString("checkpointId")?.let(readPosition) ?: position
            return QueueSnapshot(entries, selected, latest, repeat, order, tail,
                root.getBoolean("musicMode", false), sections, resumes)
        }

        fun encodeEntry(it: PlayerMediaItem) = mapOf(
            "id" to it.uuid, "url" to it.url, "service" to it.serviceId,
            "title" to it.title, "uploader" to it.uploader, "uploaderUrl" to it.uploaderUrl,
            "duration" to it.duration, "thumbnail" to it.thumbnailUrl,
            "type" to it.streamType.name,
        ).let { fields ->
            if (it.extras.has(ItemKeys.ARTIST_SELECTION)) fields + ("artistSelection" to true) else fields
        }

        fun decodeEntry(entry: JsonObject): PlayerMediaItem? {
            val id = entry.getString("id")?.takeIf(String::isNotBlank) ?: return null
            val url = entry.getString("url")?.takeIf(String::isNotBlank) ?: return null
            val service = (entry["service"] as? Number)?.toInt() ?: return null
            val type = StreamType.entries.firstOrNull { it.name == entry.getString("type") }
                ?: return null
            return PlayerMediaItem.Builder().uuid(id).url(url).serviceId(service)
                .title(entry.getString("title", ""))
                .uploader(entry.getString("uploader", ""))
                .uploaderUrl(entry.getString("uploaderUrl"))
                .duration(entry.getLong("duration"))
                .thumbnailUrl(entry.getString("thumbnail"))
                .streamType(type)
                .apply { if (entry.getBoolean("artistSelection")) putExtra(ItemKeys.ARTIST_SELECTION, true) }
                .build()
        }
    }

    // Slot equality only compares UUIDs. Replacing metadata under the same UUID must
    // still write the updated queue. Unchanged snapshots share immutable media items.
    fun differsOnlyByPosition(other: QueueSnapshot): Boolean =
        copy(positionMs = other.positionMs) == other &&
            entries.indices.all { entries[it] === other.entries[it] }

    fun encode(checkpointId: String? = null): String = JsonWriter.string(
        mapOf(
            "version" to VERSION,
            "selected" to selectedId,
            "positionMs" to positionMs,
            "repeat" to repeatMode,
            "originalOrder" to originalOrder,
            "automaticTail" to automaticTailId,
            "musicMode" to musicMode,
            "musicSections" to musicSections.map {
                it.progress.encode() + mapOf(
                    "end" to it.end, "originalEnd" to it.originalEnd, "shuffle" to it.shuffle,
                )
            },
            "entries" to entries.map(::encodeEntry),
            "playlistResumes" to playlistResumes,
        ).let { if (checkpointId == null) it else it + ("checkpointId" to checkpointId) }
    )
}
