package org.schabi.newpipe.local.bookmark

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.local.holder.LocalItemHolder
import org.schabi.newpipe.util.ThemeHelper
import kotlin.math.abs
import kotlin.math.max

/** ItemTouchHelper consumes moves and reports both release and cancellation as IDLE.
 * Observe the actual pointer before dispatch without intercepting taps or scrolling. */
internal class BookmarkList(context: Context, attrs: AttributeSet) : RecyclerView(context, attrs) {
    var drag: BookmarkDrag? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        drag?.onTouch(event)
        return super.dispatchTouchEvent(event)
    }
}

internal class BookmarkDrag(
    private val list: BookmarkList,
    private val adapter: LocalItemListAdapter,
    private val folders: BookmarkFolders,
    private val reordered: Runnable
) : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
    private val helper = ItemTouchHelper(this)
    private var item: PlaylistLocalItem? = null
    private var card: View? = null
    private var reorder = false
    private var start = RecyclerView.NO_POSITION
    private var position = RecyclerView.NO_POSITION
    private var x = 0f
    private var y = 0f
    private var candidate: BookmarkFolders.Target? = null
    private var armed = false
    private val edge = 16 * list.resources.displayMetrics.density

    private val activate = Runnable {
        val target = candidate ?: return@Runnable
        if (folders.targetAt(x, y) === target) {
            armed = true
            val accent = ThemeHelper.resolveColorFromAttr(list.context, android.R.attr.colorAccent)
            target.highlight(ColorUtils.setAlphaComponent(accent, 86))
            target.row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }
    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            if (item != null && dy != 0) hover(folders.targetAt(x, y))
        }
    }

    init {
        list.drag = this
        helper.attachToRecyclerView(list)
        list.addOnScrollListener(scrollListener)
    }

    fun detach() {
        cancel()
        list.removeOnScrollListener(scrollListener)
        helper.attachToRecyclerView(null)
        list.drag = null
    }

    fun begin(playlist: PlaylistLocalItem, holder: RecyclerView.ViewHolder, allowReorder: Boolean) {
        val index = holder.bindingAdapterPosition
        if (index == RecyclerView.NO_POSITION || (!allowReorder && !folders.hasTargets())) return
        item = playlist
        card = holder.itemView
        start = index
        position = index
        reorder = allowReorder
        setDefaultDragDirs(ItemTouchHelper.UP or ItemTouchHelper.DOWN or
            if (list.layoutManager is GridLayoutManager) ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT else 0)
        helper.startDrag(holder)
    }

    fun onTouch(event: MotionEvent) {
        if (item == null) return
        x = event.x
        y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> hover(folders.targetAt(x, y))
            MotionEvent.ACTION_UP -> finish(x >= 0 && x < list.width && y >= 0 && y < list.height)
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancel()
        }
    }

    private fun hover(target: BookmarkFolders.Target?) {
        if (target === candidate) return
        list.removeCallbacks(activate)
        candidate?.clear()
        candidate = target
        armed = false
        card?.alpha = if (target == null) 1f else 0.3f
        if (target != null) list.postDelayed(activate, 350)
    }

    fun isDragging() = item != null

    fun cancel() = finish(false)

    private fun finish(released: Boolean) {
        val playlist = item ?: return
        val target = if (released) folders.targetAt(x, y) else null
        val drop = armed && target != null && candidate === target
        item = null
        hover(null)
        card = null
        if (start != position) {
            // Only this playlist moved. One inverse move restores every crossed slot,
            // including filtered lists, even after a long drag through several rows.
            if (released && target == null) reordered.run()
            else adapter.swapItems(position, start)
        }
        if (drop) folders.drop(playlist, target)
    }

    override fun onMove(
        recyclerView: RecyclerView,
        source: RecyclerView.ViewHolder,
        target: RecyclerView.ViewHolder
    ): Boolean {
        if (source.itemView !== card || !reorder || candidate != null || target !is LocalItemHolder) {
            return false
        }
        val to = target.bindingAdapterPosition
        if (!adapter.swapItems(source.bindingAdapterPosition, to)) return false
        position = to
        return true
    }

    override fun interpolateOutOfBoundsScroll(
        recyclerView: RecyclerView, viewSize: Int, viewSizeOutOfBounds: Int,
        totalSize: Int, msSinceStartScroll: Long
    ): Int {
        // A tall grid tile can cross the top edge well before the finger reaches it.
        // Keep the target still unless the user is deliberately scrolling at the edge.
        if (candidate != null && y >= edge) return 0
        val speed = super.interpolateOutOfBoundsScroll(
            recyclerView, viewSize, viewSizeOutOfBounds, totalSize, msSinceStartScroll
        )
        return max(12, abs(speed)) * viewSizeOutOfBounds.compareTo(0)
    }

    override fun isLongPressDragEnabled() = false
    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
}
