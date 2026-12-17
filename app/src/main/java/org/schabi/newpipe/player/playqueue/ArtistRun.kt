package org.schabi.newpipe.player.playqueue

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import java.io.Serializable

internal enum class ArtistOrder {
    PAGE, SONGS, ALBUMS, SHUFFLE_ALBUMS, RADIO;

    val albums get() = this == ALBUMS || this == SHUFFLE_ALBUMS
    val mix get() = this == SONGS || this == RADIO
}

/** An unopened release, a partially consumed playlist page, or a standalone track. */
internal data class ArtistCard(
    val url: String? = null,
    val tracks: List<PlayerMediaItem> = emptyList(),
    val next: Page? = null,
    val started: Boolean = false,
) : Serializable

internal data class ArtistCursor(
    val channel: String,
    val cards: List<ArtistCard> = emptyList(),
    val more: Page? = null,
    val playedRound: Boolean = false,
    val uploads: Page? = null,
    val releasesPending: Boolean = false,
) : Serializable {
    val hasMore get() = more != null || uploads != null || releasesPending
}

/** A null limit means everything. The empty run still identifies an artist-only queue tail. */
internal data class ArtistRun(
    val order: ArtistOrder,
    val artists: List<ArtistCursor>,
    val remaining: Int? = null,
) : Serializable {
    fun encode() = mapOf(
        "order" to order.name, "remaining" to remaining,
        "artists" to artists.map { artist ->
            mapOf(
                "channel" to artist.channel, "round" to artist.playedRound,
                "more" to artist.more?.checkpoint(),
                "uploads" to artist.uploads?.checkpoint(),
                "releasesPending" to artist.releasesPending,
                "cards" to artist.cards.map { card ->
                    mapOf(
                        "url" to card.url, "next" to card.next?.checkpoint(),
                        "started" to card.started,
                        "tracks" to card.tracks.map(QueueSnapshot::encodeEntry),
                    )
                },
            )
        },
    )

    companion object {
        fun decode(json: JsonObject): ArtistRun? {
            val order = ArtistOrder.entries.find { it.name == json.getString("order") } ?: return null
            val artists = (json["artists"] as? JsonArray)?.map { raw ->
                val artist = raw as? JsonObject ?: return null
                val cards = (artist["cards"] as? JsonArray)?.map { item ->
                    val card = item as? JsonObject ?: return null
                    val tracks = (card["tracks"] as? JsonArray)?.map {
                        QueueSnapshot.decodeEntry(it as? JsonObject ?: return null) ?: return null
                    } ?: return null
                    ArtistCard(card.getString("url"), tracks,
                        (card["next"] as? JsonObject)?.restorePage(), card.getBoolean("started"))
                } ?: return null
                ArtistCursor(artist.getString("channel") ?: return null, cards,
                    (artist["more"] as? JsonObject)?.restorePage(), artist.getBoolean("round"),
                    (artist["uploads"] as? JsonObject)?.restorePage(), artist.getBoolean("releasesPending"))
            } ?: return null
            return ArtistRun(order, artists, (json["remaining"] as? Number)?.toInt())
        }
    }
}
