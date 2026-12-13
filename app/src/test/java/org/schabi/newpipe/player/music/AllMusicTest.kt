package org.schabi.newpipe.player.music

import io.reactivex.rxjava3.core.Single
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.playqueue.AllMusicPages
import org.schabi.newpipe.player.playqueue.AllMusicPlayQueue
import org.schabi.newpipe.player.playqueue.MusicCursor.Local
import org.schabi.newpipe.player.playqueue.MusicCursor.Remote
import org.schabi.newpipe.player.playqueue.MusicPage
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AllMusicTest {
    private val local = Local(1)
    private val remote = Remote(0, "https://example.org/album")
    private val url = "https://www.youtube.com/watch?v=aaaaAAAAaaa"

    private fun song(title: String, link: String = url, service: Int = 0) =
        StreamInfoItem(service, link, title, StreamType.AUDIO_STREAM)

    @Test
    fun firstOccurrenceWinsAcrossPagesAndDifferentServicesStayDistinct() {
        val pages = AllMusicPages { pin ->
            Single.just(MusicPage(if (pin == remote) {
                listOf(song("First", "https://music.youtube.com/watch?v=aaaaAAAAaaa"), song("Repeat"))
            } else {
                listOf(song("Duplicate"), song("Other service", service = 1),
                    song("Last", "https://www.youtube.com/watch?v=bbbbBBBBbbb"))
            }))
        }
        val first = pages.first(listOf(remote, local), false).blockingGet()
        val queue = checkNotNull(AllMusicPlayQueue.start(first, false))
        assertTrue(queue.isMusicMode)
        assertFalse(queue.isShuffled)
        assertEquals(listOf("First"), queue.streams.map { it.title })
        assertEquals(url, queue.item?.url)
        val next = pages.next(first.progress, false).blockingGet()
        assertEquals(listOf("Other service", "Last"), next.items.map { it.title })
        assertEquals(0, next.progress.skipped)
        queue.dispose()
    }

    @Test
    fun failedOrEmptyListsAreSkippedWithoutStartingAnEmptyQueue() {
        val pins = listOf(remote, local)
        val failed = AllMusicPages { pin ->
            if (pin == remote) throw IOException("Unavailable")
            Single.just(MusicPage(emptyList()))
        }.first(pins, false).blockingGet()
        assertNull(AllMusicPlayQueue.start(failed, false))
        assertEquals(2, failed.progress.skipped)

        val partial = AllMusicPages { pin ->
            if (pin == remote) Single.error(IOException("Offline"))
            else Single.just(MusicPage(listOf(song("Available"))))
        }.first(pins, false).blockingGet()
        assertEquals("Available", partial.items.single().title)
        assertEquals(1, partial.progress.skipped)
    }

    @Test
    fun disposingAStalledLoadCancelsThePage() {
        val subscribed = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        val result = AllMusicPages {
            Single.never<MusicPage>().doOnDispose { cancelled.countDown() }
                .doOnSubscribe { subscribed.countDown() }
        }.first(listOf(remote, local), false).test()
        assertTrue(subscribed.await(3, TimeUnit.SECONDS))
        result.dispose()
        assertTrue(cancelled.await(3, TimeUnit.SECONDS))
        result.assertNoValues()
    }
}
