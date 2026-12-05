package org.schabi.newpipe.player.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueSnapshot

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

    private fun song(id: String, artist: String) = StreamInfoItem(
        0, "https://music.youtube.com/watch?v=$id", id, StreamType.AUDIO_STREAM,
    ).apply { uploaderName = artist }
}
