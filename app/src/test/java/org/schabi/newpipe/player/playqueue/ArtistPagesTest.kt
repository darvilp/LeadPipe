package org.schabi.newpipe.player.playqueue

import io.reactivex.rxjava3.core.Single
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class ArtistPagesTest {
    private fun song(n: Int) = StreamInfoItem(
        0, "https://music.youtube.com/watch?v=${n.toString().padStart(11, 'a')}",
        "Song $n", StreamType.AUDIO_STREAM,
    ).apply { uploaderName = "Cartoons - Topic" }

    private fun albums(count: Int, read: (MusicCursor.Remote) -> Single<MusicPage>) =
        ArtistPages({ cursor, _ ->
            Single.just(cursor.copy(cards = (1..count).map { ArtistCard("album$it") }))
        }, read, Random(12))

    private fun ArtistPages.drain(first: MusicBatch): List<PlayerMediaItem> {
        val tracks = first.items.toMutableList()
        var progress = first.progress
        repeat(100) {
            if (progress.artist!!.artists.isEmpty()) return tracks
            val batch = next(progress, false).blockingGet()
            tracks += batch.items
            progress = batch.progress
        }
        error("Selection never terminated")
    }

    @Test
    fun mixedPagePlaysInPlaceWithCanonicalIdsAndNoSearch() {
        val id = "UCVUqQBZtiy34_iN0040XUkA"
        val url = "https://www.youtube.com/channel/$id"
        val album = PlaylistInfoItem(0, "https://www.youtube.com/playlist?list=OLAK5uy_12345678", "Toonage")
            .apply { uploaderName = "Cartoons" }
        val cards = listOf(song(1), album, song(3), song(4).apply { uploaderId = "UCwrong" })
        val info = object : ChannelInfo(0, id, url, url, "Cartoons - Topic",
            ServiceList.YouTube.channelLHFactory.fromUrl(url)) {
            override fun getFeaturedItems(): List<InfoItem> = cards
        }.apply { relatedItems = cards.filterIsInstance<StreamInfoItem>() }
        val reads = mutableListOf<String>()
        val pages = ArtistPages(ArtistCatalogue(info)::read, { pin ->
            reads.add(pin.url)
            Single.just(MusicPage(listOf(song(1), song(2))))
        })
        val first = pages.start(listOf(id), ArtistOrder.PAGE).blockingGet()
        assertTrue(reads.isEmpty())
        val tracks = pages.drain(first)
        assertEquals(listOf(album.url), reads)
        assertEquals(listOf("Song 1", "Song 2", "Song 3"), tracks.map { it.title })
        assertTrue(tracks.all { it.url.startsWith("https://www.youtube.com/") })
    }

    @Test
    fun mixedChannelsKeepUploadAndReleasePagesAcrossRestarts() {
        val id = "UCVUqQBZtiy34_iN0040XUkA"
        val url = "https://www.youtube.com/channel/$id"
        val youtube = ServiceList.YouTube
        val info = ChannelInfo(0, id, url, url, "Cartoons - Topic", youtube.channelLHFactory.fromUrl(url))
            .apply {
                relatedItems = listOf(song(1))
                nextPage = Page("uploads")
                tabs = listOf(youtube.channelTabLHFactory.fromUrl("$url/releases"))
            }
        for (order in ArtistOrder.entries) {
            val requests = mutableListOf<String>()
            val catalogue = ArtistCatalogue(info, { _, page ->
                requests.add(page.url)
                Single.just(CataloguePage(listOf(song(2), song(12).apply { uploaderId = "UCother" }), null))
            }, { _, page ->
                requests.add(page?.url ?: "albums")
                val n = if (page == null) 3 else 4
                val album = PlaylistInfoItem(0, "https://www.youtube.com/playlist?list=OLAK5uy_1234567$n", "Album $n")
                Single.just(CataloguePage(listOf(album), if (page == null) Page("more-albums") else null))
            })
            val pages = ArtistPages(catalogue::read, { pin ->
                Single.just(MusicPage(listOf(song(pin.url.last().digitToInt()))))
            })
            val first = pages.start(listOf(id), order).blockingGet()
            if (order == ArtistOrder.PAGE) assertTrue(requests.isEmpty())
            val queue = AllMusicPlayQueue.start(first, false)!!
            val checkpoint = QueueSnapshot.decode(queue.snapshot(0, 0).encode())!!
            val songs = pages.drain(first.copy(progress = checkpoint.musicSections.single().progress)).map { it.title }
            val expected = (if (order.albums) 3..4 else 1..4).map { "Song $it" }
            assertEquals(order.name, expected, if (order == ArtistOrder.PAGE) songs else songs.sorted())
            assertEquals(if (order.albums) 0 else 1, requests.count { it == "uploads" })
            assertEquals(1, requests.count { it == "more-albums" })
        }
    }

    @Test
    fun oneAlbumLimitIncludesItsContinuationAcrossRestartAndLeavesGlobalShuffleOff() {
        val requests = mutableListOf<String>()
        val pages = albums(100) { cursor ->
            requests.add(cursor.url)
            if (cursor.page == null) Single.just(MusicPage(listOf(song(1), song(2)),
                cursor.copy(page = Page("next"))))
            else Single.just(MusicPage(listOf(song(2), song(3))))
        }
        val first = pages.start(listOf("one"), ArtistOrder.ALBUMS, 1).blockingGet()
        assertEquals(listOf("album1"), requests)
        val queue = AllMusicPlayQueue.start(first, false)!!
        assertTrue(queue.isMusicMode)
        assertFalse(queue.isShuffled)
        assertTrue(queue.hasPendingMusic())
        val saved = QueueSnapshot.decode(queue.snapshot(127, 0).encode())!!
        val active = PlayQueue.restore(saved)!!
        assertTrue(active.hasArtistTail())
        val batch = pages.next(saved.musicSections.single().progress, false).blockingGet()
        assertEquals(listOf("Song 3"), batch.items.map { it.title })
        assertTrue(batch.progress.artist!!.artists.isEmpty())
        assertEquals(listOf("album1", "album1"), requests)
    }

    @Test
    fun unavailableLastPageStillCountsTheAlbumAlreadyStarted() {
        for (empty in listOf(false, true)) {
            val requested = mutableListOf<String>()
            val pages = albums(2) { pin ->
                requested.add(pin.url)
                when {
                    pin.url == "album2" -> Single.just(MusicPage(listOf(song(99))))
                    pin.page == null -> Single.just(MusicPage(listOf(song(1)), pin.copy(page = Page("next"))))
                    empty -> Single.just(MusicPage(emptyList()))
                    else -> Single.error(IOException())
                }
            }
            val first = pages.start(listOf("a"), ArtistOrder.ALBUMS, 1).blockingGet()
            assertEquals(listOf("Song 1"), pages.drain(first).map { it.title })
            assertEquals(listOf("album1", "album1"), requested)
        }
    }

    @Test
    fun artistAutoQueueBoundaryFollowsTheTrackAcrossEditsAndRestore() {
        val pages = albums(1) { Single.just(MusicPage(listOf(song(3)))) }
        val batch = pages.start(listOf("a"), ArtistOrder.PAGE).blockingGet()
        val queue = SinglePlayQueue(listOf(song(1), song(2)), 0).withMusicMode()
        queue.addSelection(AllMusicPlayQueue.start(batch, false)!!, next = true, ordered = true)
        assertFalse(queue.hasArtistTail())
        queue.move(1, 2)
        assertTrue(queue.hasArtistTail())
        val restored = PlayQueue.restore(QueueSnapshot.decode(queue.snapshot(0, 0).encode())!!)!!
        assertTrue(restored.hasArtistTail())
        val undo = restored.removeWithUndo(2)!!
        assertFalse(restored.hasArtistTail())
        assertTrue(restored.undoRemoval(undo))
        assertTrue(restored.hasArtistTail())
    }

    @Test
    fun albumModesNeverTreatIndividualUploadsAsAlbums() {
        val id = "UCVUqQBZtiy34_iN0040XUkA"
        val url = "https://www.youtube.com/channel/$id"
        val info = ChannelInfo(0, id, url, url, "Cartoons - Topic", ServiceList.YouTube.channelLHFactory.fromUrl(url))
            .apply { relatedItems = listOf(song(1), song(2)) }
        val pages = ArtistPages(ArtistCatalogue(info)::read)
        val batch = pages.start(listOf(id), ArtistOrder.SHUFFLE_ALBUMS, 1).blockingGet()
        assertTrue(batch.items.isEmpty())
        assertEquals(1, batch.progress.skipped)
    }

    @Test
    fun songLimitSurvivesEnqueueNextAndRestoreWithoutLosingTheRemainingSongs() {
        val calls = ConcurrentLinkedQueue<String>()
        val pages = albums(50) { pin ->
            calls.add(pin.url)
            val n = pin.url.removePrefix("album").toInt() * 10
            Single.just(MusicPage((1..10).map { song(n + it) }))
        }
        val first = pages.start(listOf("a"), ArtistOrder.SONGS, 25).blockingGet()
        assertTrue(calls.size <= 3)
        val incoming = AllMusicPlayQueue.start(first, false)!!
        val base = SinglePlayQueue(song(1000)).withMusicMode()
        base.append(listOf(PlayerMediaItem.forStreamInfoItem(song(1001))))
        base.addSelection(incoming, next = true, ordered = true)
        assertFalse(base.hasArtistTail())
        assertEquals("Song 1001", base.streams.last().title)
        val saved = QueueSnapshot.decode(base.snapshot(0, 0).encode())!!
        val section = saved.musicSections.single()
        assertEquals(1 + first.items.size, section.end)
        val items = pages.drain(first.copy(progress = section.progress))
        assertEquals(25, items.distinctBy { it.url }.size)
    }

    @Test
    fun radioRotatesBeforeRepeatingEvenWithUnevenCatalogues() {
        val pages = ArtistPages({ cursor, _ ->
            val n = cursor.channel.toInt()
            val tracks = (1..if (n == 1) 10 else 2).map { PlayerMediaItem.forStreamInfoItem(song(n * 100 + it)) }
            Single.just(cursor.copy(cards = listOf(ArtistCard(tracks = tracks))))
        }, random = Random(3))
        val first = pages.start(listOf("1", "2", "3", "4"), ArtistOrder.RADIO).blockingGet()
        val tracks = pages.drain(first)
        assertEquals(16, tracks.size)
        val artists = tracks.map { it.title.removePrefix("Song ").toInt() / 100 }
        assertEquals(setOf(1, 2, 3, 4), artists.take(4).toSet())
        assertEquals(setOf(1, 2, 3, 4), artists.drop(4).take(4).toSet())
        assertTrue(artists.drop(8).all { it == 1 })
    }

    @Test
    fun slowAndFailedSourcesCannotBlockRadioStartup() {
        val pages = ArtistPages({ cursor, _ ->
            when (cursor.channel) {
                "slow" -> Single.never()
                "bad" -> Single.error(IOException())
                else -> Single.just(cursor.copy(cards = listOf(ArtistCard(
                    tracks = listOf(PlayerMediaItem.forStreamInfoItem(song(7)))))))
            }
        })
        val batch = pages.start(listOf("slow", "bad", "ok"), ArtistOrder.RADIO)
            .timeout(3, TimeUnit.SECONDS).blockingGet()
        assertEquals("Song 7", batch.items.single().title)
        assertTrue(batch.progress.artist!!.artists.any { it.channel == "slow" })
        assertEquals(1, batch.progress.skipped)
    }

    @Test
    fun slowAlbumDoesNotDelayAShuffledSongOrDisappearFromTheSelection() {
        val pages = albums(3) { cursor ->
            if (cursor.url == "album2") Single.never()
            else Single.just(MusicPage(listOf(song(cursor.url.last().digitToInt()))))
        }
        val first = pages.start(listOf("a"), ArtistOrder.SONGS).timeout(3, TimeUnit.SECONDS).blockingGet()
        assertEquals(setOf("Song 1", "Song 3"), first.items.map { it.title }.toSet())
        assertEquals("album2", first.progress.artist!!.artists.single().cards.single().url)
    }

    @Test
    fun duplicateOnlyReleaseDoesNotConsumeAnAlbumFromTheRequestedQuantity() {
        val pages = albums(4) { cursor ->
            val tracks = if (cursor.url in setOf("album1", "album2")) listOf(song(1), song(2))
                else listOf(song(cursor.url.last().digitToInt()))
            Single.just(MusicPage(tracks))
        }
        val first = pages.start(listOf("a"), ArtistOrder.ALBUMS, 3).blockingGet()
        assertEquals(listOf("Song 1", "Song 2", "Song 3", "Song 4"), pages.drain(first).map { it.title })
    }

    @Test
    fun shuffleAlbumsSkipsFailuresAndNeverShufflesWithinARelease() {
        val pages = albums(8) { cursor ->
            val n = cursor.url.removePrefix("album").toInt()
            if (n == 1) Single.error(IOException()) else Single.just(MusicPage(listOf(song(n * 2), song(n * 2 + 1))))
        }
        val first = pages.start(listOf("a"), ArtistOrder.SHUFFLE_ALBUMS).blockingGet()
        val tracks = pages.drain(first).map { it.title.removePrefix("Song ").toInt() }
        assertEquals((4..17).toList(), tracks.sorted())
        assertFalse(tracks == tracks.sorted())
        tracks.chunked(2).forEach { assertEquals(it[0] + 1, it[1]) }
        val empty = albums(1) { Single.error(IOException()) }.start(listOf("a"), ArtistOrder.ALBUMS).blockingGet()
        assertTrue(empty.items.isEmpty())
        assertEquals(1, empty.progress.skipped)
    }
}
