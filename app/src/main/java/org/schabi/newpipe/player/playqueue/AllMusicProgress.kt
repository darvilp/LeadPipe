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
internal data class AllMusicProgress @JvmOverloads constructor(
    val pending: List<MusicCursor>,
    val seen: Set<String> = emptySet(),
    val skipped: Int = 0,
    val artist: ArtistRun? = null,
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
                    "next" to cursor.page?.checkpoint(),
                )
            }
        },
        "seen" to seen.toList(),
        "skipped" to skipped,
        "artist" to artist?.encode(),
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
                        it.restorePage() ?: return null
                    }
                    MusicCursor.Remote(service, url, page)
                }
            } ?: return null
            val seen = (json["seen"] as? JsonArray)?.mapTo(HashSet()) { it as? String ?: return null }
                ?: return null
            val artist = (json["artist"] as? JsonObject)?.let { ArtistRun.decode(it) ?: return null }
            return AllMusicProgress(pending, seen, json.getInt("skipped", 0), artist)
        }
    }
}

internal fun Page.checkpoint() = if (cookies.isNullOrEmpty()) mapOf(
    "url" to url, "id" to id, "ids" to ids, "body" to body?.let(Base64::encode),
) else null

internal fun JsonObject.restorePage(): Page? {
    val ids = (this["ids"] as? JsonArray)?.map { it as? String ?: return null }
    val body = try {
        getString("body")?.let(Base64::decode)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return Page(getString("url"), getString("id"), ids, null, body).takeIf(Page::isValid)
}
