package org.schabi.newpipe.player.playqueue

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import org.schabi.newpipe.extractor.Page
import java.io.Serializable
import kotlin.io.encoding.Base64

/** Only the original selection and its unread pages travel with the queue, never a DB or view. */
internal sealed class MusicCursor : Serializable {
    // A shuffled local list starts at a random slice, then wraps once to read its prefix.
    data class Local(val id: Long, val offset: Int = 0, val wrapAt: Int = 0) : MusicCursor()
    data class Remote(val service: Int, val url: String, val page: Page? = null) : MusicCursor()
}

/** Immutable between appends, so a checkpoint taken during a fetch resumes at the same page. */
internal data class AllMusicProgress(
    val pending: List<MusicCursor>,
    val seen: Set<String> = emptySet(),
    val skipped: Int = 0,
) : Serializable {
    fun encode() = mapOf(
        "pending" to pending.map { cursor ->
            when (cursor) {
                is MusicCursor.Local -> mapOf(
                    "local" to cursor.id, "offset" to cursor.offset, "wrap" to cursor.wrapAt,
                )
                is MusicCursor.Remote -> mapOf(
                    "service" to cursor.service, "url" to cursor.url,
                    // Never persist cookies. Replay a cookie-dependent list after process death,
                    // filtering out the tracks already supplied by this session.
                    "next" to cursor.page?.takeIf { it.cookies.isNullOrEmpty() }?.let {
                        mapOf(
                            "url" to it.url, "id" to it.id, "ids" to it.ids,
                            "body" to it.body?.let(Base64::encode),
                        )
                    },
                )
            }
        },
        "seen" to seen.toList(),
        "skipped" to skipped,
    )

    companion object {
        fun decode(json: JsonObject): AllMusicProgress? {
            val pending = (json["pending"] as? JsonArray)?.map { item ->
                val pin = item as? JsonObject ?: return null
                if (pin.has("local")) {
                    MusicCursor.Local(
                        pin.getLong("local", -1).takeIf { it >= 0 } ?: return null,
                        pin.getInt("offset", -1).takeIf { it >= 0 } ?: return null,
                        pin.getInt("wrap", 0).takeIf { it >= 0 } ?: return null,
                    )
                } else {
                    val service = pin.getInt("service", -1).takeIf { it >= 0 } ?: return null
                    val url = pin.getString("url")?.takeIf { it.isNotBlank() } ?: return null
                    val page = (pin["next"] as? JsonObject)?.let {
                        val ids = (it["ids"] as? JsonArray)?.map { id -> id as? String ?: return null }
                        val body = try {
                            it.getString("body")?.let(Base64::decode)
                        } catch (_: IllegalArgumentException) {
                            return null
                        }
                        Page(it.getString("url"), it.getString("id"), ids, null, body)
                            .takeIf(Page::isValid) ?: return null
                    }
                    MusicCursor.Remote(service, url, page)
                }
            } ?: return null
            val seen = (json["seen"] as? JsonArray)?.mapTo(HashSet()) { it as? String ?: return null }
                ?: return null
            return AllMusicProgress(pending, seen, json.getInt("skipped", 0))
        }
    }
}
