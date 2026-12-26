package org.schabi.newpipe.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.AllMusicProgress
import org.schabi.newpipe.player.playqueue.MusicCursor
import org.schabi.newpipe.player.playqueue.MusicSection
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueSnapshot

class CastQueueCodecTest {
    private val entries = (0..2).map {
        PlayerMediaItem.Builder().uuid("local-$it").serviceId(0)
            .url("https://example.com/clip/${it % 2}").title("Track $it")
            .thumbnailUrl("file:///local/album").uploaderUrl("https://example.com/channel").build()
    }
    private val video = QueueSnapshot(entries, entries.last().uuid, 15_200, 2, null, entries.last().uuid)

    private fun encode(snapshot: QueueSnapshot) = CastQueueCodec.encode(snapshot) { null }
    private fun decode(data: String) = CastQueueCodec.decode(data) { id, _ -> id }

    @Test
    fun duplicateVideosKeepSelectionAndAutomaticTailButGetNewIds() {
        val data = encode(video)
        assertFalse(data.contains("local-"))
        assertFalse(data.contains("file:"))
        val moved = decode(data)
        assertFalse(moved.musicMode)
        assertNull(moved.originalOrder)
        assertEquals(3, moved.entries.map { it.uuid }.distinct().size)
        assertEquals(moved.entries.last().uuid, moved.automaticTailId)
        assertEquals(moved.automaticTailId, moved.selectedId)
        assertEquals(entries.map { it.url }, moved.entries.map { it.url })
        assertEquals(entries.first().uploaderUrl, moved.entries.first().uploaderUrl)
        assertEquals(15_200L, moved.positionMs)
        assertEquals(2, moved.repeatMode)
    }

    @Test
    fun shuffledMusicKeepsBothOrdersButLeavesLibraryCursorsBehind() {
        val progress = AllMusicProgress(listOf(MusicCursor.Local(987654321)))
        val data = encode(video.copy(musicMode = true, originalOrder = entries.reversed().map { it.uuid },
            musicSections = listOf(MusicSection(3, 3, progress, null)), automaticTailId = null))
        assertFalse(data.contains("987654321"))
        val snapshot = decode(data)
        assertTrue(snapshot.musicSections.isEmpty())
        val queue = requireNotNull(PlayQueue.restore(snapshot))
        assertTrue(queue.isMusicMode)
        assertTrue(queue.isShuffled)
        assertEquals(2, queue.index)
        assertEquals(entries.map { it.title }, queue.streams.map { it.title })
        queue.unshuffle()
        assertEquals(0, queue.index)
        assertEquals(entries.reversed().map { it.title }, queue.streams.map { it.title })
    }

    @Test
    fun useDestinationPluginIdOrRejectEntireOffer() {
        val data = CastQueueCodec.encode(video) { "plugin.example" }
        val moved = CastQueueCodec.decode(data) { _, plugin -> if (plugin == "plugin.example") 22 else null }
        assertTrue(moved.entries.all { it.serviceId == 22 })
        assertThrows(CastQueueCodec.UnsupportedService::class.java) {
            CastQueueCodec.decode(data) { _, _ -> null }
        }
    }

    @Test
    fun rejectMalformedOrUnsafeOffers() {
        val data = encode(video.copy(originalOrder = entries.map { it.uuid }))
        for (bad in listOf(data.replace("[0,1,2]", "[0,0,1]"), data.replace("https:", "file:"),
            data.replace("15200", "-1"), data.replace("\"index\":2", "\"index\":9"),
            "x".repeat(CastQueueCodec.MAX_BYTES + 1))) {
            assertTrue(runCatching { decode(bad) }.isFailure)
        }
        assertThrows(IllegalArgumentException::class.java) { encode(QueueSnapshot.EMPTY) }
        assertThrows(IllegalArgumentException::class.java) {
            encode(video.copy(entries = List(5001) { entries.first() }))
        }
    }
}
