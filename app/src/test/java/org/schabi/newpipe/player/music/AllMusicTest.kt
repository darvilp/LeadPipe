package org.schabi.newpipe.player.music

import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.TestScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AllMusicTest {
    private val local = PlaylistMetadataEntry(1, "Road", "", 1, 2)
    private val remote = PlaylistRemoteEntity(0, "Album", "https://example.org/album", "", "Artist", -1L)
    private val url = "https://www.youtube.com/watch?v=aaaaAAAAaaa"

    private fun song(title: String, link: String = url, service: Int = 0) =
        StreamInfoItem(service, link, title, StreamType.AUDIO_STREAM)

    @Test
    fun firstOccurrenceWinsInPinOrderAndDifferentServicesStayDistinct() {
        val localLoaded = CountDownLatch(1)
        val result = AllMusic.combine(listOf(remote, local)) { pin ->
            if (pin === remote) {
                Single.fromCallable {
                    check(localLoaded.await(3, TimeUnit.SECONDS))
                    listOf(song("First", "https://music.youtube.com/watch?v=aaaaAAAAaaa"), song("Repeat"))
                }
            } else {
                Single.just(listOf(song("Duplicate"), song("Other service", service = 1),
                    song("Last", "https://www.youtube.com/watch?v=bbbbBBBBbbb")))
                    .doAfterSuccess { localLoaded.countDown() }
            }
        }.blockingGet()
        val queue = checkNotNull(result.queue)
        assertTrue(queue.isMusicMode)
        assertFalse(queue.isShuffled)
        assertEquals(listOf("First", "Other service", "Last"), queue.streams.map { it.title })
        assertEquals(url, queue.item?.url)
        assertEquals(0, result.skipped)
        queue.dispose()
    }

    @Test
    fun failedOrEmptyListsAreSkippedWithoutStartingAnEmptyQueue() {
        val failed = AllMusic.combine(listOf(remote, local)) { pin ->
            if (pin === remote) throw IOException("Unavailable")
            Single.just(emptyList())
        }.blockingGet()
        assertNull(failed.queue)
        assertEquals(2, failed.skipped)

        val partial = AllMusic.combine(listOf(remote, local)) { pin ->
            if (pin === remote) Single.error(IOException("Offline"))
            else Single.just(listOf(song("Available")))
        }.blockingGet()
        assertEquals("Available", partial.queue?.item?.title)
        assertEquals(1, partial.skipped)
        partial.queue?.dispose()
    }

    @Test
    fun remoteDeadlineStopsStalledLoadsAndKeepsLocalTracks() {
        val clock = TestScheduler()
        val subscribed = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        val result = AllMusic.combine(listOf(remote, local), clock) { pin ->
            if (pin === remote) {
                Single.never<List<StreamInfoItem>>().doOnDispose { cancelled.countDown() }
                    .doOnSubscribe { subscribed.countDown() }
            } else Single.just(listOf(song("Local")))
        }.test()
        assertTrue(subscribed.await(3, TimeUnit.SECONDS))
        clock.advanceTimeBy(15, TimeUnit.SECONDS)
        result.awaitDone(3, TimeUnit.SECONDS).assertValue { it.queue?.item?.title == "Local" && it.skipped == 1 }
        assertTrue(cancelled.await(3, TimeUnit.SECONDS))
    }
}
