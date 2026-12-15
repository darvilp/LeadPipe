package org.schabi.newpipe.local

import android.graphics.Rect
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.info_list.QuickEnqueue
import org.schabi.newpipe.local.holder.LocalPlaylistStreamCardItemHolder
import org.schabi.newpipe.local.holder.LocalPlaylistStreamGridItemHolder
import org.schabi.newpipe.local.holder.LocalPlaylistStreamItemHolder
import org.schabi.newpipe.util.OnClickGesture
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PlaylistDragTargetTest {
    @Test
    fun playlistTrackGesturesStayOnTheirOwnControls() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.DarkTheme)
            val builder = LocalItemBuilder(context)
            val parent = FrameLayout(context)
            val item = PlaylistStreamEntry(
                StreamEntity(1, 0, "https://example.invalid/song", "Song", StreamType.VIDEO_STREAM, 90, "Artist"),
                0, 1, 0
            )
            val hits = mutableListOf<String>()
            builder.onItemSelectedListener = object : OnClickGesture<LocalItem>() {
                override fun selected(selectedItem: LocalItem) = error("Unexpected playback")
                override fun drag(selectedItem: LocalItem, viewHolder: RecyclerView.ViewHolder) {
                    hits.add("drag")
                }
            }

            fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
            val list = LocalPlaylistStreamItemHolder(builder, parent)
            val grid = LocalPlaylistStreamGridItemHolder(builder, parent)
            val card = LocalPlaylistStreamCardItemHolder(builder, parent)
            for (holder in listOf(list, grid, card)) {
                holder.updateFromItem(item, null, null)
                val row = holder.itemView as ViewGroup
                val button = row.findViewById<View>(R.id.itemQuickEnqueue)
                row.recordTouches("row", hits)
                button.recordTouches("queue", hits)

                fun hit(x: Int, y: Int, expected: String) {
                    hits.clear()
                    row.touchDownAndCancel(x, y)
                    assertEquals("Touch at ($x, $y)", listOf(expected), hits)
                }

                for (enabled in listOf(true, false)) {
                    val action = if (enabled) QuickEnqueue.actionFor(row, item.toStreamInfoItem()) else null
                    QuickEnqueue.bind(row, action)
                    val width = dp(if (holder === grid) 160 else 320)
                    row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), 0)
                    row.layout(0, 0, width, row.measuredHeight)
                    val handle = row.bounds(R.id.itemHandle)
                    assertTrue("Handle $handle", handle.width() >= dp(48) && handle.height() >= dp(48))
                    hit(handle.left + 1, handle.centerY(), "drag")
                    hit(handle.right - 1, handle.centerY(), "drag")
                    if (holder === list) {
                        val edge = if (row.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1 else width - 1
                        hit(edge, 1, "drag")
                        hit(edge, row.height - 1, "drag")
                    }
                    if (enabled) {
                        val queue = row.bounds(R.id.itemQuickEnqueue)
                        assertTrue(queue.width() >= dp(48) && queue.height() >= dp(48))
                        assertTrue(!Rect.intersects(handle, queue))
                        hit(queue.centerX(), queue.centerY(), "queue")
                    }
                    val title = row.bounds(R.id.itemVideoTitleView)
                    assertTrue(title.width() >= dp(72))
                    hit(title.centerX(), title.centerY(), "row")
                }
            }
        }
    }

    private fun ViewGroup.bounds(id: Int) = Rect().also {
        val view = findViewById<View>(id)
        view.getDrawingRect(it)
        offsetDescendantRectToMyCoords(view, it)
    }

    private fun View.recordTouches(name: String, hits: MutableList<String>) {
        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) hits.add(name)
            true
        }
    }

    private fun View.touchDownAndCancel(x: Int, y: Int) {
        val time = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL)) {
            val event = MotionEvent.obtain(time, time, action, x.toFloat(), y.toFloat(), 0)
            try {
                dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }
}
