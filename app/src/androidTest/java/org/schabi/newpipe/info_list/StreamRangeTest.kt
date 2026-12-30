package org.schabi.newpipe.info_list

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.util.selection.SelectionController

class StreamRangeTest {
    @Test fun reversedAndFilteredRowsOnlySelectVisibleStreams() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val rows = listOf("Show A", "Hidden", "Show B", "Show C", "Show D")
                .mapIndexed { index, name ->
                    StreamInfoItem(0, "https://example.org/$index", name, StreamType.VIDEO_STREAM)
                }
            val adapter = InfoListAdapter(inst.targetContext)
            adapter.addInfoItemList(rows)
            adapter.setSortComparator(null, true)
            adapter.filter("Show")
            assertEquals(listOf("Show D", "Show C", "Show B", "Show A"),
                adapter.shownItems.map { it.name })
            val selection = SelectionController<String>()
            selection.enter()
            selection.setSelected(listOf(rows[0].url, rows[3].url))
            selection.selectRange(adapter.shownItems.map { it.url })
            assertEquals(setOf(rows[0].url, rows[2].url, rows[3].url), selection.selectedKeys)
            assertEquals(5, adapter.itemsList.size)
        }
    }
}
