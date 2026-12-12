package org.schabi.newpipe.database.playlist

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.extractor.ServiceList

class PlaylistBookmarkTitleTest {
    private val youtube = ServiceList.YouTube.serviceId
    private val url = "https://www.youtube.com/playlist?list=FLfixture123&index=2"

    private fun bookmark(link: String = url, service: Int = youtube) =
        PlaylistRemoteEntity(service, "Izintandokazi", link, "", "Artist", 3L)

    @Test
    fun cachedFavoritesHaveAnEnglishDisplayNameWithoutChangingTheSavedTitle() {
        val saved = bookmark()
        assertEquals("Favorites", saved.orderingName)
        assertEquals("Izintandokazi", saved.name)
        assertEquals(url, saved.url)
    }

    @Test
    fun preservesOtherBookmarksAndLocalPlaylistNames() {
        assertEquals("Izintandokazi", bookmark(url.replace("FL", "PL")).orderingName)
        assertEquals("Izintandokazi", bookmark("invalid").orderingName)
        assertEquals("Izintandokazi", bookmark(service = -1).orderingName)
        assertEquals("Izintandokazi", PlaylistMetadataEntry(1, "Izintandokazi", "", 0, 3).orderingName)
    }
}
