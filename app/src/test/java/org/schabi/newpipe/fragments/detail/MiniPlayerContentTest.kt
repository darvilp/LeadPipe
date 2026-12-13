package org.schabi.newpipe.fragments.detail

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

class MiniPlayerContentTest {
    @Test
    fun previousTrackCannotReplaceTheSelectedTracksMetadata() {
        val selected = item("country-house", "Country House", "Blur", "country-house.jpg")
        val previous = StreamInfo(0, "our-house", "our-house", "Our House").apply {
            uploaderName = "Madness"
            thumbnailUrl = "our-house.jpg"
        }

        assertEquals(MiniPlayerContent("Country House", "Blur", "country-house.jpg"),
            MiniPlayerContent.from(selected, previous))
    }

    @Test
    fun acceptsResolvedMetadataForTheSelectedTracksOriginalUrl() {
        val selected = item("track-alias", "Track", "Unknown", "search.jpg")
        val resolved = StreamInfo(0, "track-id", "track-canonical", "Track").apply {
            originalUrl = "track-alias"
            uploaderName = "Artist"
            thumbnailUrl = "album.jpg"
        }

        assertEquals(MiniPlayerContent("Track", "Artist", "album.jpg"),
            MiniPlayerContent.from(selected, resolved))
    }

    @Test
    fun matchingUrlOnADifferentServiceCannotTakeOverNowPlaying() {
        val selected = item("same", "Selected", "Artist", "selected.jpg")
        val other = StreamInfo(1, "id", "same", "Other")
        assertEquals(false, other.matchesQueueItem(selected))
        assertEquals("Selected", MiniPlayerContent.from(selected, other).title)
    }

    private fun item(url: String, title: String, artist: String, artwork: String) =
        PlayerMediaItem.Builder().serviceId(0).url(url).title(title)
            .uploader(artist).thumbnailUrl(artwork).build()
}
