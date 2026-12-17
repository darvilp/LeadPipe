package org.schabi.newpipe.player.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.database.artist.Artist
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

class ArtistAlbumsTest {
    private val youtube = ServiceList.YouTube
    private val id = "UCVUqQBZtiy34_iN0040XUkA"
    private val url = "https://www.youtube.com/channel/$id"
    private val duda = album("DUDA", "Cartoons, Morten Münster, Tobias")
    private val greatest = album("Greatest")
    private val toons = album("Toontastic")

    private fun album(name: String, credit: String = "Cartoons", prefix: String = "OLAK5uy_") =
        PlaylistInfoItem(0, "https://www.youtube.com/playlist?list=$prefix${name}00000000", name)
            .apply { uploaderName = credit }

    private fun track(index: Int) = StreamInfoItem(
        0, "https://music.youtube.com/watch?v=track0000${index.toString().padStart(2, '0')}",
        "Song $index", StreamType.VIDEO_STREAM,
    ).apply { uploaderName = "Cartoons - Topic" }

    private fun channel(
        vararg cards: InfoItem,
        releases: Boolean = false,
        title: String = "Cartoons - Topic",
    ): ChannelInfo {
        val handler = youtube.channelLHFactory.fromUrl(url)
        return object : ChannelInfo(0, id, url, url, title, handler) {
            override fun getFeaturedItems() = cards.toList()
        }.apply {
            relatedItems = cards.filterIsInstance<StreamInfoItem>()
            if (releases) tabs = listOf(youtube.channelTabLHFactory.fromUrl("$url/releases"))
        }
    }

    @Test
    fun artistUsesItsChannelIdEvenWhenTheNameIsAmbiguous() {
        val artist = ChannelInfoItem(0, "https://music.youtube.com/browse/$id", "Cartoons")
        artist.uploaderId = id
        assertEquals(url, ArtistAlbums.channelUrl(artist))
        assertEquals(url, ArtistAlbums.channelUrl(ChannelInfoItem(0, url, "Cartoons")))
        assertTrue(ArtistAlbums.isArtistChannel(channel(duda, greatest)))
        assertFalse(ArtistAlbums.isArtistChannel(channel(album("Station", prefix = "RD"))))
    }

    @Test
    fun regularVideoChannelsKeepVideoControlsOutsideMusicEvenWithAReleasesTab() {
        assertFalse(ArtistAlbums.isArtistChannel(channel(track(1), releases = true, title = "Cartoons")))
    }

    @Test
    fun featuredAlbumsIncludeCollaborationsAndExcludeOtherArtistsMixesAndRepeatedCards() {
        val info = channel(
            duda, album("CartoonSong", "Kevin MacLeod"), greatest,
            album("Station", prefix = "RD"), duda, track(0), toons,
        )
        val albums = ArtistAlbums(info)
        assertTrue(albums.canShuffleAlbums)
        assertEquals(listOf(duda, greatest, toons), albums.featured)
        assertEquals(listOf("DUDA", "Greatest", "Song 0", "Toontastic"), albums.page().map { it.name })
    }

    @Test
    fun conflictingSingleArtistIdWinsOverAnAmbiguousNameButExplicitCollaborationsRemain() {
        val other = "UCQr37RLNViAkEwli9WiaUug"
        val namesake = album("Other").apply { uploaderId = other }
        val collaboration = album("Joint", "Another artist, Cartoons").apply { uploaderId = other }
        val match = album("Correct").apply { uploaderId = id }
        val page = ArtistAlbums(channel(namesake, collaboration, match, greatest))
        assertEquals(listOf(collaboration, match, greatest), page.featured)
    }

    @Test
    fun releasesKeepReturnedOrder() {
        val albums = ArtistAlbums(channel(duda, releases = true))
        assertEquals(listOf(greatest, toons), albums.releases(listOf(greatest, toons, greatest)))
    }

    @Test
    fun noAlbumsUsesOnlyTracksFromTheArtistPage() {
        val albums = ArtistAlbums(channel(track(1), track(2).apply { uploaderId = "UCother" }))
        assertTrue(ArtistAlbums.isArtistChannel(channel(track(1))))
        assertTrue(albums.canPlay)
        assertFalse(albums.canShuffleAlbums)
        assertEquals(listOf("Song 1"), albums.page().map { it.name })
    }

    @Test
    fun importKeepsTheChannelIdentityAndOnlySuggestsTopics() {
        val topic = Artist.fromChannel(0, url, "Cartoons - Isihloko", true)
        assertEquals("Cartoons", topic?.name)
        assertEquals(id, topic?.channel)
        assertEquals(topic, Artist.fromChannel(0, "$url/?x=1", "Cartoons - Topic", true))
        assertNull(Artist.fromChannel(0, url, "Cartoons", true))
        assertNull(Artist.fromChannel(0, "@Cartoons", "Cartoons - Topic", true))
        assertNull(Artist.fromChannel(42, url, "Cartoons - Topic", true))
    }
}
