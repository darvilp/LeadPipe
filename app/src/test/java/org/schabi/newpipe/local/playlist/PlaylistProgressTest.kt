package org.schabi.newpipe.local.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType

class PlaylistProgressTest {
    private fun row(id: Long, ms: Long = 0, duration: Long = 1200, type: StreamType = StreamType.VIDEO_STREAM) =
        PlaylistStreamEntry(
            StreamEntity(id, 0, "https://example.org/$id", "Track $id", type, duration, "Uploader"),
            ms, id, id.toInt() - 1
        )

    @Test fun recentCompletionElsewhereDoesNotDisplacePartialAndContinueNeverWraps() {
        val rows = listOf(row(1), row(2, 1200000), row(3, 480000), row(4, 1200000), row(5), row(6))
        val progress = PlaylistProgress(rows, mapOf(3L to 1L, 4L to 2L), true)
        assertEquals(2, progress.watched)
        assertEquals(4320L, progress.secondsLeft)
        assertEquals(2, progress.next)
        assertEquals(480000L, progress.resumeMs)
        assertEquals(listOf("Track 3", "Track 5", "Track 6"), progress.queue(true)!!.streams.map { it.title })
        val all = progress.queue(false)!!
        assertEquals(listOf("Track 1", "Track 3", "Track 5", "Track 6"), all.streams.map { it.title })
        assertEquals(480000L, all.getRecoveryPosition(1))
    }

    @Test fun mostRecentPartialFollowsTheStreamWhenReorderedAndHonorsResumePreference() {
        val rows = listOf(row(2, 12000), row(1, 30000))
        val times = mapOf(1L to 2L, 2L to 1L)
        val progress = PlaylistProgress(rows, times, false)
        assertEquals(1, progress.next)
        assertEquals(0L, progress.resumeMs)
        assertEquals(2400L, progress.secondsLeft)
        assertTrue(progress.queue(false)!!.snapshot(0, 0).playlistResumes.isEmpty())
        val reversed = PlaylistProgress(rows.reversed(), times, true)
        assertEquals(0, reversed.next)
        assertTrue(reversed.started)
        assertEquals(30000L, reversed.resumeMs)
    }

    @Test fun endOfListOffersGapsAndClearedStateRemovesProgress() {
        val rows = listOf(row(1), row(2, 1200000), row(3), row(4, 1200000))
        val afterTwo = PlaylistProgress(rows, mapOf(2L to 10L, 4L to 1L), true)
        assertEquals(2, afterTwo.next)
        val gaps = PlaylistProgress(rows, mapOf(4L to 20L), true)
        assertNull(gaps.next)
        assertEquals(listOf("Track 1", "Track 3"), gaps.queue(true)!!.streams.map { it.title })
        val cleared = PlaylistProgress(rows.map { it.copy(progressMillis = 0) }, mapOf(4L to 20L), true)
        assertFalse(cleared.started)
        val done = PlaylistProgress(listOf(rows[1], rows[1]), emptyMap(), true)
        assertEquals(2, done.watched)
        assertTrue(done.complete)
        assertNull(done.queue(false))
        assertFalse(PlaylistProgress(emptyList(), emptyMap(), true).complete)
    }

    @Test fun completionRequiresBothThresholdsAndNeverCountsLiveOrUnknownStreams() {
        val rows = listOf(row(1, 89999, 120), row(2, 90000, 120), row(3, 1139999),
            row(4, 1140000), row(5, 1200000, -1), row(6, 1200000, type = StreamType.LIVE_STREAM))
        val progress = PlaylistProgress(rows, emptyMap(), true)
        assertEquals(listOf(0, 2, 4, 5), progress.remaining)
        assertFalse(progress.durationKnown)
    }
}
