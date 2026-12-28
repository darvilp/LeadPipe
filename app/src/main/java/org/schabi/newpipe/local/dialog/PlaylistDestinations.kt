package org.schabi.newpipe.local.dialog

import android.os.Bundle
import java.util.function.Consumer
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Flowable
import org.schabi.newpipe.R
import org.schabi.newpipe.database.playlist.FolderContents
import org.schabi.newpipe.database.playlist.PlaylistDuplicatesEntry
import org.schabi.newpipe.database.playlist.PlaylistFolder
import org.schabi.newpipe.databinding.DialogPlaylistsBinding
import org.schabi.newpipe.databinding.ItemPlaylistFolderBinding
import org.schabi.newpipe.databinding.ListPlaylistMiniItemBinding
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.PicassoHelper

/** Folder navigation is local to the picker. Searching always covers the entire library. */
internal class PlaylistDestinations(
    private val ui: DialogPlaylistsBinding,
    private val select: Consumer<PlaylistDuplicatesEntry>,
    private val create: Consumer<Bundle>,
    state: Bundle?
) : RecyclerView.Adapter<PlaylistDestinations.Holder>() {
    private var current = state?.getLong("folder") ?: 0L
    private var folders = emptyList<FolderContents>()
    private var lists = emptyList<PlaylistDuplicatesEntry>()
    private var parents = emptyMap<Long, PlaylistFolder>()
    private var visible = emptyList<PlaylistDuplicatesEntry>()
    private var folderRows = emptyList<FolderContents>()
    private var location: PlaylistFolder? = null
    private val context get() = ui.root.context

    fun save(state: Bundle) = state.putLong("folder", current)

    fun bind(entries: Flowable<List<PlaylistDuplicatesEntry>>, contents: Flowable<List<FolderContents>>,
             failure: Runnable): io.reactivex.rxjava3.disposables.Disposable {
        ui.playlistList.adapter = this
        ui.playlistSearch.doAfterTextChanged { render() }
        ui.newPlaylist.setOnClickListener {
            create.accept(Bundle().apply {
                location?.let { putLong("folder", it.uid); putString("folderName", it.name) }
            })
        }
        return Flowable.combineLatest(entries, contents, ::Pair)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ (items, rows) ->
                lists = items
                folders = rows
                parents = buildMap { rows.forEach { row -> row.local.forEach { put(it, row.folder) } } }
                if (rows.none { it.folder.uid == current }) current = 0
                render()
            }, { failure.run() })
    }

    private fun render() {
        val query = ui.playlistSearch.text.toString().trim()
        location = folders.find { it.folder.uid == current }?.folder?.takeIf { query.isEmpty() }
        folderRows = if (query.isEmpty() && location == null) folders else emptyList()
        visible = lists.filter {
            val folder = parents[it.uid]
            if (query.isEmpty()) folder == location
            else it.name.contains(query, true) || folder?.name?.contains(query, true) == true
        }
        ui.playlistDuplicate.isVisible = visible.any { it.timesStreamIsContained > 0 }
        ui.noDestinations.isVisible = itemCount == 0
        ui.playlistList.isVisible = itemCount > 0
        notifyDataSetChanged()
        ui.playlistList.scrollToPosition(0)
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view)
    private val headerSize get() = if (location != null) 1 else folderRows.size
    override fun getItemCount() = headerSize + visible.size
    override fun getItemViewType(position: Int) =
        if (position < headerSize) R.layout.item_playlist_folder else R.layout.list_playlist_mini_item

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(viewType, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        if (position < headerSize) {
            val row = ItemPlaylistFolderBinding.bind(holder.itemView)
            row.folderMenu.isVisible = false
            val folder = folderRows.getOrNull(position)
            row.folderName.setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (folder == null) R.drawable.ic_arrow_back else R.drawable.ic_playlist_folder, 0, 0, 0)
            row.folderName.text = if (folder == null) context.getString(R.string.playlist_return_root, location?.name)
                else context.getString(R.string.playlist_folder_row, folder.folder.name, folder.local.size)
            row.folderName.setOnClickListener {
                current = folder?.folder?.uid ?: 0
                render()
                ui.playlistSearch.clearFocus()
            }
            return
        }
        val item = visible[position - headerSize]
        val row = ListPlaylistMiniItemBinding.bind(holder.itemView)
        row.itemQuickEnqueue.isVisible = false
        row.itemTitleView.text = item.name
        row.itemUploaderView.text = parents[item.uid]?.name ?: context.getString(R.string.playlist_folder_root)
        row.itemUploaderView.isVisible = folders.isNotEmpty()
        row.itemStreamCountView.text = Localization.localizeStreamCountMini(context, item.streamCount)
        PicassoHelper.loadPlaylistThumbnail(item.thumbnailUrl).into(row.itemThumbnailView)
        row.root.alpha = if (item.timesStreamIsContained > 0) 0.6f else 1f
        row.root.isFocusable = true
        row.root.setOnClickListener { select.accept(item) }
    }
}
