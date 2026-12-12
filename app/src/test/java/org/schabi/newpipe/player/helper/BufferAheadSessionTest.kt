package org.schabi.newpipe.player.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferAheadSessionTest {
    @Test
    fun nextBufferIsThePlayableTimeBeyondTheCurrentItem() {
        val session = BufferAheadSession(512 * MIB)
        session.source("current", true).registerCacheable()
        session.source("next", true).registerCacheable()
        session.setWindow("current", "next", complete = true)

        assertEquals(0, session.nextBufferPercent("next", 60_000, 20_000, 20_000))
        assertEquals(1, session.nextBufferPercent("next", 60_000, 20_000, 20_250))
        assertEquals(25, session.nextBufferPercent("next", 60_000, 20_000, 35_000))
        assertEquals(25, session.nextBufferPercent("next", 60_000, 10_000, 25_000))
        assertEquals(100, session.nextBufferPercent("next", 60_000, 10_000, 71_000))
        assertEquals(0, session.nextBufferPercent("next", -1, 10_000, 25_000))
    }

    @Test
    fun nextBufferRequiresAnEligibleMatchingWindowEvenAfterQueueEditsAndSeeks() {
        val session = BufferAheadSession(512 * MIB)
        session.source("current", true).registerCacheable()
        session.source("next", true).registerCacheable()
        session.source("replacement", true).registerCacheable()
        session.source("live", false).registerCacheable()

        fun percent(id: String) = session.nextBufferPercent(id, 10_000, 2_000, 7_000)
        session.setWindow("current", "next", complete = true)
        assertEquals(50, percent("next"))
        session.setWindow("current", "next", complete = false)
        assertEquals(0, percent("next"))
        session.setWindow("current", "replacement", complete = true)
        assertEquals(0, percent("next"))
        assertEquals(50, percent("replacement"))
        session.setWindow("current", "current", complete = true)
        assertEquals(0, percent("current"))
        session.setWindow("current", "live", complete = true)
        assertEquals(0, percent("live"))
        session.setWindow("live", "next", complete = true)
        assertEquals(0, percent("next"))
        session.source("next", true).registerUncacheable()
        session.setWindow("current", "next", complete = true)
        assertEquals(0, percent("next"))
    }

    @Test
    fun currentLoadingStopsAtTheTimeOrDeviceMemoryLimit() {
        val session = BufferAheadSession(128 * MIB)
        val current = session.source("current", true).apply { registerCacheable() }
        session.setWindow(current.id, null)

        assertTrue(session.shouldLoad(current, 0, 280_000_000L, 0, false))
        assertFalse(session.shouldLoad(current, 0, 300_000_000L, 0, true))
        assertFalse(session.shouldLoad(current, 0, 280_000_000L, (32 * MIB).toInt(), true))
        assertTrue(session.shouldLoad(current, 0, 1_000_000L, (32 * MIB).toInt(), true))
    }

    @Test
    fun largeHeapStillUsesTheCurrentAbsoluteByteLimit() {
        val session = BufferAheadSession(1024 * MIB)
        val current = session.source("current", true).apply { registerCacheable() }
        session.setWindow(current.id, null)

        assertTrue(session.shouldLoad(current, 0, 60_000_000, (128 * MIB - 1).toInt(), false))
        assertFalse(session.shouldLoad(current, 0, 60_000_000, (128 * MIB).toInt(), true))
    }

    @Test
    fun nextWaitsForTheEndAndSharesOneBudgetAcrossAudioAndVideo() {
        val session = BufferAheadSession(512 * MIB, nextLimit = 100)
        val current = session.source("current", true).apply { registerCacheable() }
        val next = session.source("next", true).apply { registerCacheable() }
        val later = session.source("later", true).apply { registerCacheable() }
        session.setWindow(current.id, next.id)

        assertFalse(session.shouldLoad(next, -1000, 290_000_000, 0, true))
        assertEquals(0, next.reserveWrite("next-audio", 60))
        session.setWindow(current.id, next.id, complete = true)
        assertTrue(session.shouldLoad(next, -1000, 1_000_000, 0, false))
        assertFalse(session.shouldLoad(later, -1000, 1_000_000, 0, true))
        assertEquals(60, next.reserveWrite("next-audio", 60))
        assertEquals(40, next.reserveWrite("next-video", 60))
        assertFalse(session.shouldLoad(next, -1000, 1_000_000, 0, true))
        assertEquals(0, next.reserveWrite("next-audio", 1))
    }

    @Test
    fun aSeekOrReorderStopsSpeculativeLoadingAndDropsItsEvictionProtection() {
        val session = BufferAheadSession(512 * MIB)
        val current = session.source("current", true).apply { registerCacheable() }
        val oldNext = session.source("old", true).apply { registerCacheable() }
        val newNext = session.source("new", true).apply { registerCacheable() }
        session.setWindow(current.id, oldNext.id, complete = true)
        assertEquals(10, oldNext.reserveWrite("reorder-fixture-key", 10))
        assertTrue(BufferAheadSession.protectsKey("reorder-fixture-key"))

        session.setWindow(current.id, newNext.id)
        assertFalse(session.shouldLoad(oldNext, -1000, 10_000_000, 0, true))
        assertEquals(0, oldNext.reserveWrite("reorder-fixture-key", 10))
        assertFalse(BufferAheadSession.protectsKey("reorder-fixture-key"))
        assertFalse(session.shouldLoad(newNext, -1000, 10_000_000, 0, false))

        session.setWindow(newNext.id, oldNext.id)
        assertEquals(10, newNext.reserveWrite("now-playing", 10))
    }

    @Test
    fun liveAndUncacheableSourcesKeepNormalLoading() {
        val session = BufferAheadSession(512 * MIB)
        val live = session.source("live", false).apply { registerCacheable() }
        val uncacheable = session.source("uncacheable", true).apply {
            registerCacheable()
            registerUncacheable()
        }
        session.setWindow(live.id, uncacheable.id)
        assertFalse(session.shouldLoad(live, 0, 10_000_000, 0, false))
        assertTrue(session.shouldLoad(uncacheable, -1000, 10_000_000, 0, true))
        assertFalse(session.canExtendCurrent(uncacheable.id))
    }

    @Test
    fun repeatedItemCanLoadAnotherPeriodWithoutSpendingTheNextItemBudget() {
        val session = BufferAheadSession(512 * MIB)
        val current = session.source("current", true).apply { registerCacheable() }
        session.setWindow(current.id, current.id, complete = true)

        assertTrue(session.shouldLoad(current, -1000, 20_000_000, 0, false))
        assertEquals(64, current.reserveWrite("repeat-fixture-key", 64))
        assertEquals(0L, current.nextWritten.get())
    }

    companion object {
        private const val MIB = 1024L * 1024
    }
}
