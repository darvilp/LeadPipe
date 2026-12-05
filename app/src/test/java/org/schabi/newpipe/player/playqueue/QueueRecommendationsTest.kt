package org.schabi.newpipe.player.playqueue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

class QueueRecommendationsTest {
    @Test
    fun automaticQueueSkipsSameYoutubeIdAndUsesNextEligibleItemInOrder() {
        val alreadyQueued = track("aaaaAAAAaaa")
        val duplicate = track("aaaaAAAAaaa", "https://music.youtube.com/watch?v=aaaaAAAAaaa")
        val next = track("bbbbBBBBbbb")
        val last = track("ccccCCCCccc")

        assertEquals(
            next,
            QueueRecommendations.nextAutomatic(
                sequenceOf(duplicate, next, last), listOf(PlayerMediaItem.forStreamInfoItem(alreadyQueued)),
            ),
        )
        assertNull(QueueRecommendations.nextAutomatic(
            List(25) { duplicate }.asSequence() + next,
            listOf(PlayerMediaItem.forStreamInfoItem(alreadyQueued)),
        ))
    }

    @Test
    fun explicitBatchKeepsRepetitionsAndStopsAtTenPlayableItems() {
        val repeated = track("aaaaAAAAaaa")
        val info = StreamInfo(0, "fixture", "https://example.invalid/seed", "Current").apply {
            relatedItems = listOf(PlaylistInfoItem(0, "https://example.invalid/list", "Playlist")) +
                List(12) { repeated }
        }

        assertEquals(List(10) { repeated }, QueueRecommendations.upNextBatch(info))
    }

    @Test
    fun wholeQueueSamplesMoreThanTheBeginningAndInterleavesRecommendations() {
        val entries = List(11) { index ->
            PlayerMediaItem.forStreamInfoItem(track(index.toString()))
        }
        val seeds = QueueRecommendations.additionalSeeds(entries, 1)
        assertEquals(listOf("0", "4", "7", "10"), seeds.map { it.title })

        val first = track("first")
        val second = track("second")
        val third = track("third")
        val fourth = track("fourth")
        assertEquals(
            listOf(first, second, third, fourth, first),
            QueueRecommendations.mixBatches(
                listOf(listOf(first, third, first), listOf(second, fourth)),
            ),
        )
    }

    private fun track(id: String, url: String = "https://youtu.be/$id"): StreamInfoItem =
        StreamInfoItem(0, url, id, StreamType.VIDEO_STREAM)
}
