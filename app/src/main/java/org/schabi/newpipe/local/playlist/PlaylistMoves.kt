package org.schabi.newpipe.local.playlist

import android.graphics.Color
import android.text.InputType
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.doOnLayout
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import org.schabi.newpipe.R
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.databinding.DialogEditTextBinding
import org.schabi.newpipe.databinding.DialogPlaylistPlacementBinding
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.util.SortMode

/** One controller per local playlist view. A filter never restricts placement destinations. */
internal class PlaylistMoves(
    private val list: RecyclerView,
    private val adapter: LocalItemListAdapter,
    private val changed: Runnable
) {
    private val context = list.context
    private val inflater = LayoutInflater.from(context)
    private var dialog: AlertDialog? = null
    private var undo: Snackbar? = null

    fun dismissUndo() {
        undo?.dismiss()
        undo = null
    }

    fun detach() {
        dialog?.dismiss()
        dismissUndo()
    }

    private fun AlertDialog.Builder.open(): AlertDialog = show().also { current ->
        dialog = current
        current.setOnDismissListener { if (dialog === current) dialog = null }
    }

    private fun message(text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun show(items: List<LocalItem>) {
        if (items.isEmpty()) return
        val sort = adapter.sortMode
        if (sort != SortMode.ORIGIN && sort != SortMode.ORIGIN_REVERSE) {
            return message(R.string.move_requires_original_order)
        }
        val rows = adapter.itemsList.map { it as PlaylistStreamEntry }
        val keys = items.associate {
            val entry = it as PlaylistStreamEntry
            entry.joinIndex to entry.streamId
        }
        val selected = rows.indices.filterTo(hashSetOf()) {
            keys[rows[it].joinIndex] == rows[it].streamId
        }
        if (selected.size != items.size) return message(R.string.playlist_move_changed)

        val plan = PlaylistPlacement(rows.size, selected)
        if (plan.remaining.isEmpty()) return message(R.string.playlist_move_unchanged)
        val ids = rows.map { it.streamId }
        fun place(offset: Int) {
            val order = plan.order(offset)
            if (order.indices.all { it == order[it] }) return message(R.string.playlist_move_unchanged)
            if (!applyOrder(sort, ids, order)) return
            val text = if (items.size == 1) {
                context.getString(R.string.playlist_move_done, offset + 1)
            } else {
                context.getString(R.string.playlist_move_group_done, offset + 1, offset + items.size)
            }
            val expected = order.map(ids::get)
            undo = Snackbar.make(list, text, Snackbar.LENGTH_LONG)
                .setActionTextColor(Color.YELLOW)
                .setAction(R.string.undo) {
                    applyOrder(sort, expected, PlaylistPlacement.inverse(order))
                }.also { it.show() }
        }

        val options = listOf(R.string.move_to_top, R.string.move_to_bottom,
            R.string.playlist_move_position, R.string.playlist_move_before, R.string.playlist_move_after)
        AlertDialog.Builder(context)
            .setTitle(R.string.playlist_move_to)
            .setItems(options.map(context::getString).toTypedArray()) { _, which ->
                when (options[which]) {
                    R.string.move_to_top -> place(0)
                    R.string.move_to_bottom -> place(plan.remaining.size)
                    R.string.playlist_move_position -> position(plan, ::place)
                    else -> destination(rows, plan, options[which] == R.string.playlist_move_after, ::place)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .open()
    }

    // Room can replace the row objects and renumber their join indices during a dialog or Undo.
    // Apply the permutation to fresh rows, and only while the sequence still matches.
    private fun applyOrder(sort: SortMode, expected: List<Long>, order: List<Int>): Boolean {
        val current = adapter.itemsList
        if (adapter.sortMode != sort || current.size != expected.size ||
            current.indices.any { (current[it] as PlaylistStreamEntry).streamId != expected[it] }
        ) {
            message(R.string.playlist_move_changed)
            return false
        }
        val rows = order.mapIndexed { index, source ->
            val row = current[source] as PlaylistStreamEntry
            val join = if (sort == SortMode.ORIGIN) index else order.lastIndex - index
            if (row.joinIndex == join) row else row.copy(joinIndex = join)
        }
        adapter.setPlaylistOrder(rows)
        changed.run()
        return true
    }

    private fun position(plan: PlaylistPlacement, place: (Int) -> Unit) {
        val binding = DialogEditTextBinding.inflate(inflater)
        val input = binding.dialogEditText
        val limit = plan.remaining.size + 1
        input.inputType = InputType.TYPE_CLASS_NUMBER
        input.imeOptions = EditorInfo.IME_ACTION_DONE
        input.hint = context.getString(R.string.playlist_move_range, limit)
        val picker = AlertDialog.Builder(context)
            .setTitle(R.string.playlist_move_position)
            .setView(binding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.playlist_move_confirm, null)
            .open()
        val confirm = picker.getButton(AlertDialog.BUTTON_POSITIVE)
        confirm.setOnClickListener {
            val offset = plan.offsetFor(input.text.toString())
            if (offset == null) {
                input.requestFocus()
                input.error = context.getString(R.string.playlist_move_invalid, limit)
            } else {
                picker.dismiss()
                place(offset)
            }
        }
        input.setOnEditorActionListener { _, action, _ ->
            action == EditorInfo.IME_ACTION_DONE && confirm.performClick()
        }
    }

    private fun destination(
        rows: List<PlaylistStreamEntry>,
        plan: PlaylistPlacement,
        after: Boolean,
        place: (Int) -> Unit
    ) {
        val binding = DialogPlaylistPlacementBinding.inflate(inflater)
        // Keep the search field still as matches disappear, within the space above the keyboard.
        binding.root.doOnLayout { it.minimumHeight = it.height }
        // Filter offsets, not track IDs. The position in the filtered results is not a destination.
        val results = object : BaseAdapter() {
            var matches = plan.remaining.indices.toList()

            override fun getCount() = matches.size
            override fun getItem(position: Int) = matches[position]
            override fun getItemId(position: Int) = getItem(position).toLong()
            override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                val view = recycled ?: inflater.inflate(android.R.layout.simple_list_item_2, parent, false)
                val index = plan.remaining[getItem(position)]
                val track = rows[index].streamEntity
                view.findViewById<TextView>(android.R.id.text1).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    text = context.getString(R.string.playlist_move_result, index + 1, track.title)
                }
                view.findViewById<TextView>(android.R.id.text2).text = track.uploader
                return view
            }
        }
        binding.destinations.adapter = results
        binding.destinations.emptyView = binding.noDestinations
        binding.destinationSearch.doAfterTextChanged { text ->
            val query = text.toString().trim()
            results.matches = plan.remaining.indices.filter {
                val track = rows[plan.remaining[it]].streamEntity
                track.title.contains(query, ignoreCase = true) || track.uploader.contains(query, ignoreCase = true)
            }
            results.notifyDataSetChanged()
            binding.destinations.setSelection(0)
        }
        val picker = AlertDialog.Builder(context)
            .setTitle(if (after) R.string.playlist_move_after else R.string.playlist_move_before)
            .setView(binding.root)
            .setNegativeButton(R.string.cancel, null)
            .open()
        binding.destinations.setOnItemClickListener { _, _, position, _ ->
            picker.dismiss()
            place(results.getItem(position) + if (after) 1 else 0)
        }
    }
}
