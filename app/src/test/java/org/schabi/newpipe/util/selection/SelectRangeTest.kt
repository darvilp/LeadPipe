package org.schabi.newpipe.util.selection

import org.junit.Assert.assertEquals
import org.junit.Test

class SelectRangeTest {
    @Test fun rangeUsesDisplayedOrderAndPreservesHiddenPicks() {
        val selection = SelectionController<Long>()
        selection.enter()
        selection.setSelected(listOf(5L, 80L, 3L))
        var changes = 0
        selection.setListener { changes++ }
        val visible = listOf(8L, 3L, 20L, 2L, 5L, 7L)
        selection.selectRange(visible)
        assertEquals(setOf(3L, 20L, 2L, 5L, 80L), selection.selectedKeys)
        selection.selectRange(visible)
        assertEquals(1, changes)
    }

    @Test fun oneVisibleEndpointDoesNotExtendToAHiddenSelection() {
        val selection = SelectionController<String>()
        selection.enter()
        selection.setSelected(listOf("hidden", "second"))
        selection.selectRange(listOf("first", "second", "last"))
        assertEquals(setOf("second", "hidden"), selection.selectedKeys)
    }
}
