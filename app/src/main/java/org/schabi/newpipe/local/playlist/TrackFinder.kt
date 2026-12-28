package org.schabi.newpipe.local.playlist

import android.content.Context
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.doOnLayout
import androidx.core.widget.doAfterTextChanged
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.DialogPlaylistPlacementBinding

internal object TrackFinder {
    data class Row(val position: Int, val title: String, val uploader: String)

    fun show(
        context: Context,
        title: Int,
        rows: List<Row>,
        open: (AlertDialog.Builder) -> AlertDialog = { it.show() },
        select: (Int) -> Unit
    ) {
        val inflater = LayoutInflater.from(context)
        val binding = DialogPlaylistPlacementBinding.inflate(inflater)
        // Keep the search field still as matches disappear, within the space above the keyboard.
        binding.root.doOnLayout { it.minimumHeight = it.height }
        // Filter offsets, not track IDs. The position in the filtered results is not a destination.
        val results = object : BaseAdapter() {
            var matches = rows.indices.toList()

            override fun getCount() = matches.size
            override fun getItem(position: Int) = matches[position]
            override fun getItemId(position: Int) = getItem(position).toLong()
            override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                val view = recycled ?: inflater.inflate(android.R.layout.simple_list_item_2, parent, false)
                val track = rows[getItem(position)]
                view.findViewById<TextView>(android.R.id.text1).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    text = context.getString(R.string.playlist_move_result, track.position, track.title)
                }
                view.findViewById<TextView>(android.R.id.text2).text = track.uploader
                return view
            }
        }
        binding.destinations.adapter = results
        binding.destinations.emptyView = binding.noDestinations
        binding.destinationSearch.doAfterTextChanged { text ->
            val query = text.toString().trim()
            results.matches = rows.indices.filter {
                val track = rows[it]
                track.title.contains(query, ignoreCase = true) || track.uploader.contains(query, ignoreCase = true)
            }
            results.notifyDataSetChanged()
            binding.destinations.setSelection(0)
        }
        val picker = open(AlertDialog.Builder(context)
            .setTitle(title)
            .setView(binding.root)
            .setNegativeButton(R.string.cancel, null))
        binding.destinations.setOnItemClickListener { _, _, position, _ ->
            picker.dismiss()
            select(results.getItem(position))
        }
    }
}
