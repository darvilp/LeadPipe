package org.schabi.newpipe.player.playqueue

import io.reactivex.rxjava3.android.plugins.RxAndroidPlugins
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.plugins.RxJavaPlugins
import io.reactivex.rxjava3.schedulers.Schedulers
import io.reactivex.rxjava3.schedulers.TestScheduler
import io.reactivex.rxjava3.subjects.SingleSubject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.playqueue.MusicCursor.Local
import org.schabi.newpipe.player.playqueue.MusicCursor.Remote
import java.io.IOException
import java.util.concurrent.TimeUnit

class AllMusicPlayQueueTest {
    private val timer = TestScheduler()

    @Before
    fun setup() {
        RxAndroidPlugins.setInitMainThreadSchedulerHandler { Schedulers.trampoline() }
        RxAndroidPlugins.setMainThreadSchedulerHandler { Schedulers.trampoline() }
        RxJavaPlugins.setIoSchedulerHandler { Schedulers.trampoline() }
        RxJavaPlugins.setComputationSchedulerHandler { timer }
    }

    @After
    fun cleanup() {
        RxAndroidPlugins.reset()
        RxJavaPlugins.reset()
    }

    private fun song(id: Long, host: String = "www", service: Int = 0) = StreamInfoItem(
        service, "https://$host.youtube.com/watch?v=${id.toString().padStart(11, 'A')}",
        "Song $id", StreamType.AUDIO_STREAM,
    )

    @Test
    fun orderedPlaybackLoadsOnePageAndRefillsAtEightRemainingWithoutRepeatingRemovedSongs() {
        val requested = mutableListOf<MusicCursor>()
        val pins = listOf(Local(1), Local(2))
        val pages = AllMusicPages { cursor ->
            requested += cursor
            Single.just(when (cursor) {
                Local(1) -> MusicPage((1L..12L).map { song(it) }, Local(1, 12))
                Local(1, 12) -> MusicPage(listOf(song(1, "music"), song(13)))
                else -> MusicPage(listOf(song(13), song(1, service = 1), song(14)))
            })
        }
        val first = pages.first(pins, false).blockingGet()
        val queue = AllMusicPlayQueue(0, first.items, first.progress, pages)
        assertEquals(12, queue.size())
        assertFalse(queue.isComplete)
        assertFalse(queue.isFullyLoaded)
        queue.index = 2
        queue.refillIfNeeded()
        assertEquals(listOf(Local(1)), requested)
        queue.index = 3
        queue.remove(0)
        queue.refillIfNeeded()
        assertEquals("Song 4", queue.item?.title)
        assertEquals(listOf(Local(1), Local(1, 12)), requested)
        assertEquals((2L..13L).map { "Song $it" }, queue.streams.map { it.title })
        queue.fetch()
        queue.fetch()
        assertEquals(listOf(Local(1), Local(1, 12), Local(2)), requested)
        assertEquals(listOf(1, 0), queue.streams.takeLast(2).map { it.serviceId })
        assertTrue(queue.isFullyLoaded)
    }

    @Test
    fun shuffleUsesAtMostThreePinsAndEventuallyVisitsEveryPageOnce() {
        val pins = (1L..20L).map { Local(it) }
        val requested = mutableListOf<MusicCursor>()
        val pages = AllMusicPages { cursor ->
            requested += cursor
            val pin = cursor as Local
            Single.just(MusicPage(
                listOf(song(0), song(pin.id * 2 + pin.offset)),
                if (pin.offset == 0) pin.copy(offset = 1) else null,
            ))
        }
        val first = pages.first(pins, true).blockingGet()
        assertEquals(3, requested.size)
        assertEquals(4, first.items.size)
        val queue = AllMusicPlayQueue(0, first.items, first.progress, pages)
        queue.shuffleFromStart()
        val selected = queue.item
        repeat(20) { queue.fetch() }
        assertTrue(queue.isComplete)
        assertEquals(40, requested.distinct().size)
        assertEquals(40, requested.size)
        assertEquals(41, queue.size())
        assertEquals(41, queue.streams.distinctBy { it.url }.size)
        assertEquals(selected, queue.item)
        assertTrue(queue.isShuffled)
        queue.unshuffle()
        assertEquals(selected, queue.item)
    }

    @Test
    fun shuffleStartupDoesNotWaitForSlowPinsOrLoseThem() {
        val slow = SingleSubject.create<MusicPage>()
        val pages = AllMusicPages { if (it == Local(1)) Single.just(MusicPage(listOf(song(1)))) else slow }
        val pending = Remote(0, "https://example.org/slow")
        val result = pages.first(listOf(Local(1), pending), true).test()
        assertTrue(slow.hasObservers())
        timer.advanceTimeBy(250, TimeUnit.MILLISECONDS)
        result.assertValue { it.items.size == 1 && it.progress.pending == listOf(pending) && it.progress.skipped == 0 }
        assertFalse(slow.hasObservers())
    }

    @Test
    fun failedAndEmptyPinsYieldToPlayablePinsAndDuplicatesCanFinishTheQueue() {
        val pages = AllMusicPages {
            when (it) {
                Local(1) -> throw IOException("unavailable")
                Local(2) -> Single.just(MusicPage(emptyList()))
                else -> Single.just(MusicPage(listOf(song(3))))
            }
        }
        val first = pages.first((1L..4L).map { Local(it) }, false).blockingGet()
        assertEquals(2, first.progress.skipped)
        val queue = AllMusicPlayQueue(0, first.items, first.progress, pages)
        queue.fetch()
        assertEquals(1, queue.size())
        assertTrue(queue.isComplete)
        assertFalse(queue.isFullyLoaded)
        assertNull(AllMusicPlayQueue.start(pages.first(emptyList(), false).blockingGet(), false))
    }

    @Test
    fun onlyOneRequestAtATimeAndDisposedQueuesNeverAppend() {
        val pending = SingleSubject.create<MusicPage>()
        var reads = 0
        val pages = AllMusicPages {
            reads++
            pending
        }
        val queue = AllMusicPlayQueue(0, emptyList(), AllMusicProgress(listOf(Local(1))), pages)
        queue.refillIfNeeded()
        queue.fetch()
        assertEquals(1, reads)
        assertTrue(pending.hasObservers())
        queue.dispose()
        assertFalse(pending.hasObservers())
        pending.onSuccess(MusicPage(listOf(song(1))))
        assertTrue(queue.isEmpty)
    }

    @Test
    fun shortTrackEndingBeforeTheNextPageArrivesAdvancesExactlyOnce() {
        val slow = SingleSubject.create<MusicPage>()
        val pages = AllMusicPages { if (it == Local(1)) Single.just(MusicPage(listOf(song(1)))) else slow }
        val first = pages.first(listOf(Local(1), Local(2)), false).blockingGet()
        val queue = AllMusicPlayQueue(0, first.items, first.progress, pages)
        queue.refillIfNeeded()
        assertTrue(slow.hasObservers())
        queue.onTrackEnded()
        slow.onSuccess(MusicPage(listOf(song(2), song(3))))
        assertEquals("Song 2", queue.item?.title)
    }

    @Test
    fun offlinePinsShareOneDeadlineAndLaterMusicStaysEligible() {
        val remote = (1..10).map { Remote(0, "https://example.org/$it") }
        val requested = mutableListOf<MusicCursor>()
        val pages = AllMusicPages {
            requested.add(it)
            if (it is Local) Single.just(MusicPage(listOf(song(1)))) else Single.never()
        }
        val pins = remote + Local(1) + Remote(0, "https://example.org/later")
        val first = pages.first(pins, false).test()
        timer.advanceTimeBy(15, TimeUnit.SECONDS)
        first.assertValue { it.items.size == 1 && it.progress.skipped == 10 &&
            it.progress.pending == pins.takeLast(1) }
        assertEquals(remote.take(3) + Local(1), requested)
    }

    @Test
    fun duplicatePagesAreSkippedInOneRefillWhileRetainingOrder() {
        val pins = (1L..10L).map { Local(it) }
        val pages = AllMusicPages {
            Single.just(MusicPage(listOf(song(if (it == pins.last()) 2 else 1))))
        }
        val first = pages.first(pins, false).blockingGet()
        val next = pages.next(first.progress, false).blockingGet()
        assertEquals(listOf("Song 2"), next.items.map { it.title })
        assertTrue(next.progress.pending.isEmpty())
        assertEquals(0, next.progress.skipped)
    }

    @Test
    fun savedShuffleRetainsNextPageLocalOffsetAndDuplicateHistory() {
        val body = byteArrayOf(0, 1, -1)
        val remote = Remote(0, "https://example.org/list", Page("https://example.org/page", body))
        val pages = AllMusicPages { Single.just(MusicPage(listOf(song(1), song(2)))) }
        val loaded = pages.first(listOf(Local(1), remote, Local(5, 32, 21)), false).blockingGet()
        val progress = loaded.progress
        val queue = checkNotNull(AllMusicPlayQueue.start(loaded.copy(progress = progress), true))
        val restored = PlayQueue.restore(checkNotNull(QueueSnapshot.decode(queue.snapshot(345, 0).encode())))
            as AllMusicPlayQueue
        assertTrue(restored.isShuffled)
        assertTrue(restored.isMusicMode)
        assertFalse(restored.isComplete)
        assertEquals(queue.item?.uuid, restored.item?.uuid)
        assertEquals(345L, restored.getRecoveryPosition(restored.index))
        assertEquals(progress.seen, restored.progress.seen)
        assertEquals(Local(5, 32, 21), restored.progress.pending.last())
        assertArrayEquals(body, (restored.progress.pending.first() as Remote).page?.body)
        val fresh = AllMusicPlayQueue.start(pages.first(listOf(Local(1)), false).blockingGet(), false)
        restored.unshuffle()
        assertEquals(fresh?.streams?.map { it.url }, restored.streams.map { it.url })
        assertNotEquals(fresh, restored)
    }
}
