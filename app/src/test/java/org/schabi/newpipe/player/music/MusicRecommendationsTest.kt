package org.schabi.newpipe.player.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueSnapshot
import org.schabi.newpipe.player.playqueue.SinglePlayQueue

class MusicRecommendationsTest {
    @Test
    fun picksAnUnqueuedSongFromTheSameArtist() {
        val duplicate = song("aaaaAAAAaaa", "The Artist")
        val unrelated = song("bbbbBBBBbbb", "Other Artist")
        val next = song("ccccCCCCccc", "The Artist")
        val queued = listOf(PlayerMediaItem.forStreamInfoItem(
            duplicate, "https://www.youtube.com/watch?v=aaaaAAAAaaa",
        ))

        assertEquals(next, MusicRecommendations.nextTrack(
            "The Artist - Topic", listOf(duplicate, unrelated, next), queued,
        ))
        assertNull(MusicRecommendations.nextTrack(
            "The Artist", listOf(duplicate, unrelated), queued,
        ))
    }

    @Test
    fun musicQueueRestoresWithTheCanonicalYoutubeUrl() {
        val track = song("aaaaAAAAaaa", "The Artist")
        val queue = MusicMode.queueFor(track)
        val payload = queue.snapshot(1200, 0).encode()
        val restored = checkNotNull(PlayQueue.restore(checkNotNull(QueueSnapshot.decode(payload))))

        assertEquals(true, restored.isMusicMode)
        assertEquals("https://www.youtube.com/watch?v=aaaaAAAAaaa", restored.item?.url)
        assertEquals(1200L, restored.getRecoveryPosition(restored.index))
        val legacy = payload.replace("\"musicMode\":true,", "")
        assertEquals(false, QueueSnapshot.decode(legacy)?.musicMode)
    }

    @Test
    fun togglingModeKeepsTheSelectedTrackAndManualEntriesAndDropsThePendingSuggestion() {
        val current = song("aaaaAAAAaaa", "Artist")
        val later = song("bbbbBBBBbbb", "Artist")
        val suggestion = song("ccccCCCCccc", "Artist")
        val queue = SinglePlayQueue(listOf(later, current, later), 1)
        queue.appendAutoQueued(listOf(PlayerMediaItem.forStreamInfoItem(suggestion)))
        val original = queue.streams.take(3)
        queue.setRecovery(1, 4200L)

        assertEquals(true, queue.changeMusicMode(true))
        assertEquals(original, queue.streams)
        assertEquals(1, queue.index)
        assertEquals(4200L, queue.getRecoveryPosition(queue.item!!))
        assertEquals(true, queue.snapshot(4200L, 0).musicMode)

        queue.appendAutoQueued(listOf(PlayerMediaItem.forStreamInfoItem(suggestion)))
        queue.index = 3
        assertEquals(true, queue.changeMusicMode(false))
        assertEquals(suggestion.url, queue.item?.url)
        assertEquals(4, queue.size())
        assertEquals(false, queue.snapshot(4200L, 0).musicMode)
    }

    @Test
    fun wholeQueueSearchesOnlyDistinctYoutubeArtistsWithinTheLimit() {
        val queue = listOf(
            song("aaaaAAAAaaa", "the artist - Topic"),
            song("bbbbBBBBbbb", "DJ Two"),
            song("ccccCCCCccc", "DJ TWO"),
            song("ddddDDDDddd", " "),
            song("eeeeEEEEeee", "Third"),
            song("ffffFFFFfff", "Fourth"),
            song("ggggGGGGggg", "Fifth"),
            song("hhhhHHHHhhh", "Sixth"),
        ).map { PlayerMediaItem.forStreamInfoItem(it) }

        assertEquals(
            listOf("The Artist", "DJ Two", "Third", "Fourth", "Fifth"),
            MusicRecommendations.artistsForBatch("The Artist", queue),
        )
    }

    private fun song(id: String, artist: String) = StreamInfoItem(
        0, "https://music.youtube.com/watch?v=$id", id, StreamType.AUDIO_STREAM,
    ).apply { uploaderName = artist }
}
