package org.schabi.newpipe.player

import com.google.android.exoplayer2.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemainingPlaybackTimeTest {
    @Test
    fun predictsClockTimeAtTheCurrentSpeedAcrossMidnight() {
        val now = 23 * 3_600_000L + 45 * 60_000L
        assertEquals(now + 30 * 60_000L, estimatedFinishMillis(now, 45 * 60_000L, 1.5f))
        assertEquals(now + 90 * 60_000L, estimatedFinishMillis(now, 45 * 60_000L, 0.5f))
        assertEquals(now + 25_000, estimatedFinishMillis(now, 25_000, 1f))
        assertNull(estimatedFinishMillis(now, 0, 1f))
        assertNull(estimatedFinishMillis(now, C.TIME_UNSET, 1f))
        assertNull(estimatedFinishMillis(now, 20_000, 0f))
        assertNull(estimatedFinishMillis(now, 20_000, Float.NaN))
    }

    @Test
    fun subtractsMediaPositionFromDuration() {
        assertEquals(1_800_000L, remainingPlaybackTimeMillis(2_700_000, 900_000))
    }

    @Test
    fun clampsThePositionAtBothEnds() {
        assertEquals(30_000L, remainingPlaybackTimeMillis(30_000, -500))
        assertEquals(0L, remainingPlaybackTimeMillis(30_000, 32_000))
    }

    @Test
    fun unknownDurationsDoNotProduceARemainingTime() {
        assertNull(remainingPlaybackTimeMillis(C.TIME_UNSET, 5_000))
        assertNull(remainingPlaybackTimeMillis(0, 5_000))
    }
}
