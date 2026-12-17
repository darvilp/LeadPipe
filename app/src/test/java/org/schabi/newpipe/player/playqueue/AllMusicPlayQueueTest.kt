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
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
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
    fun savedArtistRadioRefillsFromBufferedTracksAndStopsAtTheArtistBoundary() {
        val tracks = (1L..3L).map { PlayerMediaItem.forStreamInfoItem(song(it)) }
        val pages = ArtistPages(catalogue = { cursor, _ ->
            Single.just(cursor.copy(cards = listOf(ArtistCard(tracks = tracks))))
        })
        val first = pages.start(listOf("Cartoons"), ArtistOrder.RADIO).blockingGet()
        val queue = checkNotNull(AllMusicPlayQueue.start(first, false))
        val saved = checkNotNull(QueueSnapshot.decode(queue.snapshot(4321, 0).encode()))
        val restored = checkNotNull(PlayQueue.restore(saved))
        assertTrue(restored.hasPendingMusic())
        restored.refillIfNeeded()
        restored.refillIfNeeded()
        assertEquals(tracks.map { it.title }, restored.titles())
        assertTrue(restored.isComplete)
        assertTrue(restored.hasArtistTail())
        restored.append(listOf(PlayerMediaItem.forStreamInfoItem(song(4))))
        assertFalse(restored.hasArtistTail())
    }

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
        val snapshot = checkNotNull(QueueSnapshot.decode(queue.snapshot(345, 0).encode()))
        val restored = checkNotNull(PlayQueue.restore(snapshot))
        val saved = restored.snapshot(345, 0).musicSections.single().progress
        assertTrue(restored.isShuffled)
        assertTrue(restored.isMusicMode)
        assertFalse(restored.isComplete)
        assertEquals(queue.item?.uuid, restored.item?.uuid)
        assertEquals(345L, restored.getRecoveryPosition(restored.index))
        assertEquals(progress.seen, saved.seen)
        assertEquals(Local(5, 32, 21), saved.pending.last())
        assertArrayEquals(body, (saved.pending.first() as Remote).page?.body)
        val fresh = AllMusicPlayQueue.start(pages.first(listOf(Local(1)), false).blockingGet(), false)
        restored.unshuffle()
        assertEquals(fresh?.streams?.map { it.url }, restored.streams.map { it.url })
        assertNotEquals(fresh, restored)
    }

    private fun selection(pages: AllMusicPages, vararg ids: Long, shuffle: Boolean = false): AllMusicPlayQueue {
        val first = pages.first(ids.map { Local(it) }, shuffle).blockingGet()
        return AllMusicPlayQueue(0, first.items, first.progress, pages).apply {
            withMusicMode()
            if (shuffle) shuffleFromStart()
        }
    }

    private fun PlayQueue.titles() = streams.map { it.title }

    private fun restored(queue: PlayQueue, pages: AllMusicPages): PlayQueue {
        val saved = checkNotNull(QueueSnapshot.decode(queue.snapshot(4321, 0).encode()))
        return checkNotNull(PlayQueue.restore(saved.copy(
            musicSections = saved.musicSections.map { it.copy(pages = pages) },
        )))
    }

    @Test
    fun addToEndFetchesOnePageRetainsTheActiveModeAndStaysBeforeLaterAppends() {
        val reads = mutableListOf<MusicCursor>()
        val pages = AllMusicPages {
            reads += it
            Single.just(when (it) {
                Local(1) -> MusicPage((1L..32L).map { id -> song(id) }, Local(1, 32))
                Local(1, 32) -> MusicPage(listOf(song(32), song(33)))
                else -> MusicPage(listOf(song(34)))
            })
        }
        val queue = SinglePlayQueue(song(0))
        val playing = queue.item
        queue.appendAutoQueued(SinglePlayQueue(song(500)).streams)
        selection(pages, 1, 2).enqueueInto(queue, next = false, inOrder = false)
        queue.append(SinglePlayQueue(song(99)).streams)
        queue.refillIfNeeded()
        assertEquals(listOf(Local(1)), reads)
        assertEquals(playing, queue.item)
        assertFalse(queue.isMusicMode)
        assertFalse(queue.isFullyLoaded)
        assertEquals(34, queue.size())
        queue.index = 23
        queue.refillIfNeeded()
        assertEquals(1, reads.size)
        queue.index = 24
        queue.refillIfNeeded()
        assertEquals(listOf(Local(1), Local(1, 32)), reads)
        val resumed = restored(queue, pages)
        assertEquals(4321L, resumed.getRecoveryPosition(24))
        resumed.index = 25
        resumed.refillIfNeeded()
        assertEquals(listOf(Local(1), Local(1, 32), Local(2)), reads)
        assertTrue(resumed.isFullyLoaded)
        assertEquals(((0..34) + 99).map { "Song $it" }, resumed.titles())
    }

    @Test
    fun shuffleAddToEndSurvivesRestartWithoutShufflingTheActiveQueue() {
        val requested = mutableListOf<Long>()
        val pages = AllMusicPages {
            val pin = (it as Local).id
            requested += pin
            Single.just(MusicPage(listOf(song(pin))))
        }
        val active = SinglePlayQueue(listOf(song(0), song(1)), 1)
        val request = selection(pages, *(2L..11L).toList().toLongArray(), shuffle = true)
        request.enqueueInto(active, next = false, inOrder = false)
        assertEquals(3, requested.size)
        assertEquals(listOf("Song 0", "Song 1") + request.titles(), active.titles())
        assertFalse(active.isShuffled)
        val queue = restored(active, pages)
        assertEquals(true, queue.snapshot(0, 0).musicSections.single().shuffle)
        queue.fetch()
        assertEquals(6, requested.size)
        repeat(5) { queue.fetch() }
        assertEquals((2L..11L).toList(), requested.sorted())
        assertEquals((0..11).map { "Song $it" }.toSet(), queue.titles().toSet())
        assertEquals(active.item, queue.item)
        assertFalse(queue.isShuffled)
        assertTrue(queue.isComplete)
    }

    @Test
    fun nextAndAppendKeepIndependentPositionsAcrossUndoTrimShuffleAndRestore() {
        val pages = AllMusicPages {
            Single.just(MusicPage(listOf(song((it as Local).id))))
        }
        val queue = SinglePlayQueue(listOf(song(0), song(1), song(4)), 1)
        selection(pages, 5, 6).enqueueInto(queue, next = false, inOrder = true)
        selection(pages, 2, 3).enqueueInto(queue, next = true, inOrder = true)
        queue.append(SinglePlayQueue(song(7)).streams)
        assertEquals(listOf(0, 1, 2, 4, 5, 7).map { "Song $it" }, queue.titles())
        assertTrue(queue.undoRemoval(checkNotNull(queue.removeWithUndo(2))))
        assertTrue(queue.removeBeforeCurrent(checkNotNull(queue.previewRemoveBeforeCurrent())))
        queue.shuffle()
        val resumed = restored(queue, pages)
        resumed.fetch()
        resumed.unshuffle()
        resumed.fetch()
        assertEquals((1..7).map { "Song $it" }, resumed.titles())
        assertEquals("Song 1", resumed.item?.title)
        assertTrue(resumed.isComplete)
    }

    @Test
    fun slowEnqueueNextWaitsAtBoundaryAndAdvancesOnlyOnce() {
        val slow = SingleSubject.create<MusicPage>()
        val pages = AllMusicPages { if (it == Local(1)) Single.just(MusicPage(listOf(song(1)))) else slow }
        val queue = SinglePlayQueue(listOf(song(0), song(3)), 0)
        selection(pages, 1, 2).enqueueInto(queue, next = true, inOrder = true)
        queue.refillIfNeeded()
        queue.index = 1
        assertTrue(queue.hasMusicNext())
        queue.offsetIndex(1)
        assertEquals("Song 1", queue.item?.title)
        queue.onTrackEnded()
        slow.onSuccess(MusicPage(listOf(song(2))))
        assertEquals((0..3).map { "Song $it" }, queue.titles())
        assertEquals("Song 2", queue.item?.title)
        assertFalse(queue.hasMusicNext())
    }

    @Test
    fun laterManualSelectionWinsOverSlowInFlightMusicAndDoesNotDrainIt() {
        val slow = SingleSubject.create<MusicPage>()
        var reads = 0
        val pages = AllMusicPages {
            reads++
            if (it == Local(1)) Single.just(MusicPage(listOf(song(1)))) else slow
        }
        val queue = SinglePlayQueue(listOf(song(0), song(4)), 0)
        selection(pages, 1, 2, 3).enqueueInto(queue, next = true, inOrder = true)
        queue.index = 1
        queue.onTrackEnded()
        queue.index = 2
        slow.onSuccess(MusicPage(listOf(song(2))))
        queue.refillIfNeeded()
        assertEquals("Song 4", queue.item?.title)
        assertEquals(3, queue.index)
        assertEquals(2, reads)
    }

    @Test
    fun duplicateOnlyLastPageAdvancesToThePreviouslyQueuedItem() {
        val pages = AllMusicPages { Single.just(MusicPage(listOf(song(1)))) }
        val queue = SinglePlayQueue(listOf(song(0), song(2)), 0)
        selection(pages, 1, 2).enqueueInto(queue, next = true, inOrder = true)
        queue.index = 1
        queue.offsetIndex(1)
        assertEquals("Song 2", queue.item?.title)
        assertTrue(queue.isComplete)
    }

    @Test
    fun serviceHandoffKeepsTheContinuationAndLegacySingleCursorRestoresAtTheTail() {
        val pages = AllMusicPages { Single.just(MusicPage(listOf(song((it as Local).id)))) }
        val request = selection(pages, 1, 2)
        val copy = org.schabi.newpipe.util.SerializedUtils.clone(request, PlayQueue::class.java)
        val queue = SinglePlayQueue(song(0))
        (copy as AllMusicPlayQueue).enqueueInto(queue, next = false, inOrder = false)
        val saved = queue.snapshot(1, 0)
        assertEquals(listOf(Local(2)), saved.musicSections.single().progress.pending)
        val legacy = com.grack.nanojson.JsonParser.`object`().from(saved.encode())
        legacy.remove("musicSections")
        legacy["allMusic"] = saved.musicSections.single().progress.encode()
        val restored = checkNotNull(QueueSnapshot.decode(com.grack.nanojson.JsonWriter.string(legacy)))
        val active = checkNotNull(PlayQueue.restore(restored))
        assertEquals(2, active.snapshot(1, 0).musicSections.single().end)
        assertFalse(active.isComplete)
    }

    @Test
    fun nextAtAnUnfilledBoundaryPlaysTheEntireNewSelectionBeforeTheOlderRemainder() {
        val pages = AllMusicPages { Single.just(MusicPage(listOf(song((it as Local).id)))) }
        val queue = selection(pages, 1, 4)
        selection(pages, 2, 3).enqueueInto(queue, next = true, inOrder = true)
        queue.append(SinglePlayQueue(song(5)).streams)
        val resumed = restored(queue, pages)
        resumed.fetch()
        resumed.fetch()
        assertEquals((1..5).map { "Song $it" }, resumed.titles())
    }

    @Test
    fun undoOfTheFollowingItemLeavesItAfterPendingPages() {
        val pages = AllMusicPages { Single.just(MusicPage(listOf(song((it as Local).id)))) }
        val queue = selection(pages, 1, 2)
        queue.append(SinglePlayQueue(song(3)).streams)
        assertTrue(queue.undoRemoval(checkNotNull(queue.removeWithUndo(1))))
        queue.fetch()
        assertEquals(listOf("Song 1", "Song 2", "Song 3"), queue.titles())
    }

    @Test
    fun movingTracksAcrossABoundaryWhileLoadingKeepsTheCurrentItemAndEditedOrder() {
        val slow = SingleSubject.create<MusicPage>()
        val pages = AllMusicPages { if (it == Local(1)) Single.just(MusicPage(listOf(song(1), song(2)))) else slow }
        val queue = SinglePlayQueue(listOf(song(0), song(3), song(5)), 0)
        selection(pages, 1, 4).enqueueInto(queue, next = true, inOrder = true)
        queue.refillIfNeeded()
        queue.move(3, 1)
        queue.move(2, 4)
        slow.onSuccess(MusicPage(listOf(song(4))))
        assertEquals(listOf(0, 3, 2, 4, 5, 1).map { "Song $it" }, queue.titles())
        assertEquals("Song 0", queue.item?.title)
    }

    @Test
    fun trimmingPastUnfinishedMusicCancelsItsPendingRead() {
        val slow = SingleSubject.create<MusicPage>()
        val pages = AllMusicPages { if (it == Local(1)) Single.just(MusicPage(listOf(song(1)))) else slow }
        val queue = selection(pages, 1, 2)
        queue.append(SinglePlayQueue(song(3)).streams)
        queue.refillIfNeeded()
        assertTrue(slow.hasObservers())
        queue.index = 1
        assertTrue(queue.removeBeforeCurrent(checkNotNull(queue.previewRemoveBeforeCurrent())))
        assertFalse(slow.hasObservers())
        assertTrue(queue.isComplete)
        assertEquals(listOf("Song 3"), queue.titles())
    }
}
