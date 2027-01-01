package org.schabi.newpipe.player.playqueue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

class QueueSnapshotTest {
    @Test
    fun onlyUnchangedQueuesCanReuseTheStoredEntries() {
        val entries = listOf("a", "b").map {
            PlayerMediaItem.Builder().uuid(it).url("https://example.com/$it")
                .title("Original").streamType(StreamType.VIDEO_STREAM).build()
        }
        val base = QueueSnapshot(entries, "a", 1000, 0, null, null)
        val next = base.copy(entries = entries.toList(), positionMs = 5000)
        assertTrue(next.differsOnlyByPosition(base))
        listOf(
            next.copy(entries = entries.reversed()), next.copy(selectedId = "b"),
            next.copy(entries = listOf(entries[0].copy(title = "Updated"), entries[1])),
            next.copy(musicMode = true), next.copy(repeatMode = 1),
            next.copy(automaticTailId = "b"), next.copy(originalOrder = listOf("b", "a")),
            next.copy(playlistResumes = mapOf("a" to 20L)),
            next.copy(musicSections = listOf(MusicSection(1, 1, AllMusicProgress(emptyList()), true))),
        ).forEach { assertFalse(it.differsOnlyByPosition(base)) }
        assertEquals(base, QueueSnapshot.decode(base.encode()) { error("Legacy snapshot") })
        assertEquals(base, QueueSnapshot.decode(base.encode("v1")) { null })
        assertEquals(next, QueueSnapshot.decode(base.encode("v1")) {
            assertEquals("v1", it)
            next.positionMs
        })
    }

    @Test
    fun roundTripsLargeShuffledQueueWithDuplicateVideos() {
        val entries = (0 until 10_000).map {
            PlayerMediaItem.Builder().uuid("entry-$it")
                .url("https://example.com/video/${it % 2}").title("Video ${it % 2}")
                .duration(120).streamType(StreamType.VIDEO_STREAM).build()
        }
        val snapshot = QueueSnapshot(
            entries.reversed(), entries[42].uuid, 23_000, 2, entries.map { it.uuid }, null
        )
        val restored = checkNotNull(QueueSnapshot.decode(snapshot.encode()))
        assertEquals(snapshot, restored)
        assertEquals(entries[42].url, restored.entries.first { it.uuid == restored.selectedId }.url)
        assertEquals(120L, restored.entries.first().duration)
        val queue = checkNotNull(PlayQueue.restore(restored))
        assertEquals(entries[42].uuid, queue.item?.uuid)
        assertEquals(23_000L, queue.getRecoveryPosition(queue.index))
        assertTrue(queue.isShuffled)
        // The player enables shuffle on its new engine after restoring the ordered queue.
        queue.shuffle()
        assertEquals(entries.asReversed().map { it.uuid }, queue.streams.map { it.uuid })
        assertEquals(entries.lastIndex - 42, queue.index)
        queue.unshuffle()
        assertEquals(entries.map { it.uuid }, queue.streams.map { it.uuid })
        assertEquals(42, queue.index)
    }

    @Test
    fun copyingBetweenQueuesCreatesFreshSlotsAndKeepsTheirIndependentOrder() {
        fun item(id: String) = PlayerMediaItem.Builder().uuid(id)
            .url("https://example.org/$id").streamType(StreamType.VIDEO_STREAM).build()
        val video = QueueSnapshot(listOf(item("v"), item("later")), "v", 9800, 1,
            listOf("later", "v"), null)
        val music = QueueSnapshot(listOf(item("song"), item("suggestion")), "song", 4100, 2,
            null, "suggestion", true)
        val source = checkNotNull(PlayQueue.restore(video))
        val target = checkNotNull(PlayQueue.restore(music))
        val firstCopy = SinglePlayQueue(checkNotNull(source.item), true)
        val secondCopy = SinglePlayQueue(checkNotNull(source.item), true)
        target.addSelection(firstCopy, next = false, ordered = false)
        target.addSelection(secondCopy, next = true, ordered = false)
        val updated = checkNotNull(QueueSnapshot.decode(target.snapshot(4100, 2).encode()))
        assertEquals(listOf("song", secondCopy.item!!.uuid, firstCopy.item!!.uuid),
            updated.entries.map { it.uuid })
        assertEquals(3, (updated.entries.drop(1).map { it.uuid } + "v").distinct().size)
        assertEquals(listOf(source.item!!.url, source.item!!.url), updated.entries.drop(1).map { it.url })
        assertNull(updated.automaticTailId)
        assertTrue(updated.musicMode)
        assertEquals("song", updated.selectedId)
        assertEquals(4100L, updated.positionMs)
        assertEquals(video, source.snapshot(source.getRecoveryPosition(0), 1))
    }

    @Test
    fun rejectsInvalidSnapshotsAndReadsAClearMarker() {
        assertNull(QueueSnapshot.decode("{"))
        assertNull(QueueSnapshot.decode("""{"version":2,"entries":[]}"""))
        assertNull(QueueSnapshot.decode("""{"version":1,"entries":[{}]}"""))
        assertEquals(QueueSnapshot.EMPTY, QueueSnapshot.decode(QueueSnapshot.EMPTY.encode()))
    }

    @Test
    fun pendingPlaylistPositionsBelongToSlotsAndSurviveEnqueueUndoAndRestart() {
        val items = listOf("active", "first", "later").map {
            PlayerMediaItem.Builder().uuid(it).url("https://example.org/repeated")
                .title(it).duration(120).streamType(StreamType.VIDEO_STREAM).build()
        }
        val active = SinglePlayQueue(0, listOf(items.first()))
        val incoming = SinglePlayQueue(0, items.drop(1))
        val playAll = SinglePlayQueue(0, items.drop(1))
        assertEquals(playAll, incoming)
        incoming.setPlaylistResume(1, 30000)
        assertTrue(playAll != incoming)
        active.addSelection(incoming, next = false, ordered = true)
        val removed = checkNotNull(active.removeWithUndo(2))
        assertTrue(active.snapshot(5000, 0).playlistResumes.isEmpty())
        assertTrue(active.undoRemoval(removed))
        val restored = checkNotNull(PlayQueue.restore(
            checkNotNull(QueueSnapshot.decode(active.snapshot(5000, 0).encode()))))
        assertEquals(5000L, restored.getRecoveryPosition(0))
        assertEquals(PlayQueue.RECOVERY_UNSET, restored.getRecoveryPosition(1))
        assertEquals(30000L, restored.getRecoveryPosition(2))
        restored.unsetRecovery(2)
        assertTrue(restored.snapshot(5000, 0).playlistResumes.isEmpty())
        assertEquals(PlayQueue.RECOVERY_UNSET, restored.getRecoveryPosition(2))
    }
}
