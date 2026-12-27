package org.schabi.newpipe.local.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistPlacementTest {
    @Test fun firstAndLastAndNumberedPositionsAreFinalBlockStarts() {
        val plan = PlaylistPlacement(6, setOf(4, 1))
        assertEquals(listOf(1, 4, 0, 2, 3, 5), plan.order(0))
        assertEquals(listOf(0, 2, 1, 4, 3, 5), plan.order(plan.offsetFor("3")!!))
        assertEquals(listOf(0, 2, 3, 5, 1, 4), plan.order(plan.remaining.size))
        assertEquals(4, plan.offsetFor(" 5 ")!!)
        for (value in listOf("", "-1", "0", "6", "1.5", "abc", "999999999999")) {
            assertNull(plan.offsetFor(value))
        }
    }

    @Test fun destinationOffsetsIgnoreMovedItemsOnBothSides() {
        val plan = PlaylistPlacement(7, setOf(0, 2, 6))
        assertEquals(listOf(1, 3, 4, 5), plan.remaining)
        val target = plan.remaining.indexOf(4)
        assertEquals(listOf(1, 3, 0, 2, 6, 4, 5), plan.order(target))
        assertEquals(listOf(1, 3, 4, 0, 2, 6, 5), plan.order(target + 1))
    }

    @Test fun movingOneDuplicateLeavesTheOtherInPlace() {
        val tracks = listOf("A", "B", "A", "C")
        val order = PlaylistPlacement(4, setOf(2)).order(3)
        assertEquals(listOf("A", "B", "C", "A"), order.map(tracks::get))
        assertEquals(listOf(0, 1, 3, 2), order)
    }

    @Test fun undoRestoresEveryOccurrenceForAllSmallSelectionsAndOffsets() {
        for (size in 1..8) {
            val all = (0 until size).toList()
            for (mask in 1 until (1 shl size)) {
                val picked = all.filter { mask and (1 shl it) != 0 }
                val plan = PlaylistPlacement(size, picked.reversed().toSet())
                for (offset in 0..plan.remaining.size) {
                    val order = plan.order(offset)
                    assertEquals(picked, order.subList(offset, offset + picked.size))
                    assertEquals(all - picked.toSet(), order.filterNot { it in picked })
                    assertEquals(all, PlaylistPlacement.inverse(order).map(order::get))
                }
            }
        }
    }
}
