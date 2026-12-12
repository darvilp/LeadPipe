package org.schabi.newpipe.player.music

import io.reactivex.rxjava3.core.Single
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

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
        val result = albums.load(false) { item ->
            val number = listOf(duda, greatest, toons).indexOf(item) + 1
            Single.just(listOf(track(number)))
        }.blockingGet()
        val queue = checkNotNull(result.queue)
        assertEquals(listOf("Song 1", "Song 2", "Song 3"), queue.streams.map { it.title })
        assertTrue(queue.isMusicMode)
        assertFalse(queue.isShuffled)
        assertTrue(queue.streams.all { it.url.startsWith("https://www.youtube.com/watch?v=") })
        assertEquals(0, result.skippedAlbums)
    }

    @Test
    fun releasesKeepTheirOrderEvenIfTheSecondAlbumArrivesFirst() {
        val second = CountDownLatch(1)
        val albums = ArtistAlbums(channel(duda, releases = true))
        val result = albums.load(false, loadReleases = { Single.just(listOf(greatest, toons)) }) {
            Single.fromCallable {
                if (it == greatest) {
                    assertTrue(second.await(3, TimeUnit.SECONDS))
                    listOf(track(1), track(2))
                } else {
                    second.countDown()
                    listOf(track(3), track(4))
                }
            }
        }.blockingGet()
        assertEquals(listOf("Song 1", "Song 2", "Song 3", "Song 4"), result.queue!!.streams.map { it.title })
    }

    @Test
    fun shuffleMovesWholeAlbumsAndLeavesTrackShuffleOff() {
        val albums = ArtistAlbums(channel(duda, greatest, toons))
        val batches = listOf(listOf(1), listOf(2, 3, 4), listOf(5, 6))
        val seed = (0..10).first { batches.shuffled(Random(it)) != batches }
        val result = albums.load(true, Random(seed)) { item ->
            Single.just(batches[listOf(duda, greatest, toons).indexOf(item)].map(::track))
        }.blockingGet()
        val queue = checkNotNull(result.queue)
        assertEquals(batches.shuffled(Random(seed)).flatten().map { "Song $it" }, queue.streams.map { it.title })
        assertFalse(queue.isShuffled)
    }

    @Test
    fun unavailableAlbumsAreSkippedAndNoEmptyQueueIsSent() {
        val albums = ArtistAlbums(channel(greatest, toons, releases = true))
        val result = albums.load(false, loadReleases = { Single.error(IOException()) }) {
            if (it == greatest) Single.error(IOException()) else Single.just(listOf(track(3)))
        }.blockingGet()
        assertEquals(listOf("Song 3"), result.queue!!.streams.map { it.title })
        assertEquals(1, result.skippedAlbums)
        val empty = ArtistAlbums(channel(greatest)).load(false) { Single.just(emptyList()) }.blockingGet()
        assertNull(empty.queue)
    }

    @Test
    fun noAlbumsUsesOnlyTracksFromTheArtistPage() {
        val albums = ArtistAlbums(channel(track(1), track(2).apply { uploaderId = "UCother" }))
        assertTrue(albums.canPlay)
        assertFalse(albums.canShuffleAlbums)
        val result = albums.load(false).blockingGet()
        assertEquals(listOf("Song 1"), result.queue!!.streams.map { it.title })
    }
}
