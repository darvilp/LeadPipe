package org.schabi.newpipe.fragments.list.comments

import android.view.Menu
import android.view.View
import android.widget.Button
import androidx.appcompat.widget.PopupMenu
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.comments.CommentsInfo
import java.util.function.IntConsumer

/** Shows the current comment order and opens a menu of the service's available orders. */
class CommentsSortMenu(
    private val button: Button,
    private val onSortSelected: IntConsumer,
) {
    private var orders = emptyList<String>()
    private var selected = -1
    private var popup: PopupMenu? = null

    init {
        button.setOnClickListener { show() }
    }

    fun update(info: CommentsInfo) {
        dismiss()
        orders = info.sortOrders.map(::translatedTitle)
        selected = info.sortOrder
        button.text = orders.getOrNull(selected)
        button.visibility = if (!info.isCommentsDisabled && orders.size > 1 &&
            selected in orders.indices
        ) View.VISIBLE else View.GONE
    }

    fun dismiss() {
        popup?.dismiss()
    }

    private fun show() {
        val menu = PopupMenu(button.context, button)
        orders.forEachIndexed { index, title -> menu.menu.add(Menu.NONE, index, index, title) }
        menu.menu.setGroupCheckable(Menu.NONE, true, true)
        menu.menu.findItem(selected).isChecked = true
        menu.setOnMenuItemClickListener { item ->
            if (item.itemId != selected) {
                selected = item.itemId
                button.text = orders[selected]
                onSortSelected.accept(selected)
            }
            true
        }
        menu.setOnDismissListener { popup = null }
        popup = menu
        menu.show()
    }

    private fun translatedTitle(title: String): String = when (title) {
        // YouTube requests use Zulu to preserve original video titles.
        "Phezulu", "Top", "Top comments" -> button.context.getString(R.string.comments_sort_top)
        "Okusha", "Newest", "Newest first" -> button.context.getString(R.string.newest_first)
        else -> title
    }
}
