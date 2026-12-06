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
    fun upNextCandidatesSkipNonStreamsAndStopAtTenPerSource() {
        val tracks = List(12) { track("track-$it") }
        val info = StreamInfo(0, "fixture", "https://example.invalid/seed", "Current").apply {
            relatedItems = listOf(PlaylistInfoItem(0, "https://example.invalid/list", "Playlist")) +
                tracks
        }

        assertEquals(tracks.take(10), QueueRecommendations.upNextBatch(info))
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
        val queue = SinglePlayQueue(track("current"))
        val added = QueueRecommendations.appendUpNext(
            queue, listOf(listOf(first, third, first), listOf(second, fourth)),
        )
        assertEquals(4, added)
        assertEquals(listOf("current", "first", "second", "third", "fourth"), queue.streams.map { it.title })
    }

    @Test
    fun repeatingUpNextSkipsExistingVideosAndKeepsTheAutomaticTail() {
        val queue = SinglePlayQueue(track("current"))
        val tail = PlayerMediaItem.forStreamInfoItem(track("aaaaAAAAaaa"))
        queue.appendAutoQueued(listOf(tail))
        val candidates = listOf(
            track("aaaaAAAAaaa", "https://music.youtube.com/watch?v=aaaaAAAAaaa"),
            track("bbbbBBBBbbb"),
            track("bbbbBBBBbbb", "https://www.youtube.com/watch?v=bbbbBBBBbbb"),
        )

        assertEquals(1, QueueRecommendations.appendUpNext(queue, listOf(candidates)))
        assertEquals(0, QueueRecommendations.appendUpNext(queue, listOf(candidates)))
        assertEquals(listOf("current", "aaaaAAAAaaa", "bbbbBBBBbbb"), queue.streams.map { it.title })
        assertEquals(tail.uuid, queue.getItem(1)?.uuid)
        assertEquals(0, queue.index)
    }

    @Test
    fun musicBatchFindsUnqueuedSongsAfterTenPreviouslyQueuedResults() {
        val queued = List(10) { track("queued-$it") }
        val queue = SinglePlayQueue(queued, 0).withMusicMode()
        val next = List(12) {
            val id = "newSong" + it.toString().padStart(4, '0')
            track(id, "https://music.youtube.com/watch?v=$id")
        }

        assertEquals(10, QueueRecommendations.appendUpNext(queue, listOf(queued + next)))
        assertEquals(next.take(10).map { it.name }, queue.streams.drop(10).map { it.title })
        assertEquals("https://www.youtube.com/watch?v=newSong0000", queue.getItem(10)?.url)
    }

    private fun track(id: String, url: String = "https://youtu.be/$id"): StreamInfoItem =
        StreamInfoItem(0, url, id, StreamType.VIDEO_STREAM)
}
