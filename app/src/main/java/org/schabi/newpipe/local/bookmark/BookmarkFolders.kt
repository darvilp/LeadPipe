package org.schabi.newpipe.local.bookmark

import android.graphics.Color
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.children
import androidx.core.view.isNotEmpty
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.R
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.FolderContents
import org.schabi.newpipe.database.playlist.PlaylistFolder
import org.schabi.newpipe.database.playlist.PlaylistFolderDao
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.databinding.DialogEditTextBinding
import org.schabi.newpipe.databinding.ItemPlaylistFolderBinding
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.local.LocalItemListAdapter.PlaylistFilter
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.util.SortMode
import org.schabi.newpipe.util.utils
import java.util.function.Consumer
import java.util.function.Predicate

/** A folder is a filter on the full bookmark order. Never hand a partial list to BookmarkOrder. */
internal class BookmarkFolders(
    private val list: RecyclerView,
    private val adapter: LocalItemListAdapter,
    private val dao: PlaylistFolderDao,
    private val disposables: CompositeDisposable,
    private val changed: Runnable,
    private val failure: Consumer<Throwable>,
    restoredId: Long
) {
    private val context = list.context
    private val inflater = LayoutInflater.from(context)
    private val header = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
        )
    }
    private var local = emptyMap<Long, Long>()
    private var remote = emptyMap<Long, Long>()
    private var folders = emptyList<PlaylistFolder>()
    private var ordered = emptyList<PlaylistFolder>()
    private val targets = mutableListOf<Target>()
    private var selecting = false
    var currentId = restoredId
        private set

    fun observe() {
        disposables.add(dao.observe().observeOn(AndroidSchedulers.mainThread()).subscribe({ rows ->
            folders = rows.map(FolderContents::folder)
            local = buildMap { rows.forEach { row -> row.local.forEach { put(it, row.folder.uid) } } }
            remote = buildMap { rows.forEach { row -> row.remote.forEach { put(it, row.folder.uid) } } }
            if (folders.none { it.uid == currentId }) currentId = 0
            changed.run()
        }, failure::accept))
    }

    fun hasFolders() = folders.isNotEmpty()

    private fun parent(item: PlaylistLocalItem): Long = when (item) {
        is PlaylistMetadataEntry -> local[item.uid]
        is PlaylistRemoteEntity -> remote[item.uid]
        else -> null
    } ?: 0L

    fun back(): Boolean {
        if (currentId == 0L) return false
        open(0)
        return true
    }

    private fun open(id: Long) {
        currentId = id
        changed.run()
        list.scrollToPosition(0)
    }

    fun setSelecting(active: Boolean) {
        selecting = active
        header.alpha = if (active) 0.5f else 1f
        header.children.forEach { row ->
            (row as LinearLayout).children.forEach { it.isEnabled = !active }
        }
    }

    /** Root search includes filed playlists. In a folder the same search stays scoped to it. */
    fun render(mode: PlaylistFilter, sort: SortMode, query: String): Boolean {
        val current = folders.find { it.uid == currentId }
        val globalSearch = current == null && query.isNotEmpty()
        val filter = if (globalSearch || folders.isEmpty()) null else
            Predicate<PlaylistLocalItem> { parent(it) == currentId }
        adapter.setFolderFilter(filter)
        targets.clear()
        header.removeAllViews()
        ordered = when (sort) {
            SortMode.SORT_NAME, SortMode.SORT_NAME_REVERSE ->
                folders.sortedWith { a, b -> utils.compareNames(a.name, b.name) }
            else -> folders
        }.let { if (sort == SortMode.SORT_NAME_REVERSE || sort == SortMode.ORIGIN_REVERSE) it.reversed() else it }
        if (current != null) {
            addRow(current, context.getString(R.string.playlist_folder_row, current.name,
                adapter.currentItemsList.size), true)
            if (adapter.currentItemsList.isEmpty()) {
                val message = when {
                    query.isNotEmpty() -> R.string.search_no_results
                    mode != PlaylistFilter.ALL -> R.string.playlist_folder_no_matches
                    else -> R.string.playlist_folder_empty
                }
                val info = ItemPlaylistFolderBinding.inflate(inflater, header, true)
                info.folderMenu.visibility = View.GONE
                info.folderName.apply {
                    setText(message)
                    isFocusable = false
                    setCompoundDrawables(null, null, null, null)
                }
            }
        } else if (folders.isNotEmpty()) {
            val pins = MusicPlaylists.read(context)
            val counts = adapter.itemsList.asSequence().filterIsInstance<PlaylistLocalItem>()
                .filter { mode == PlaylistFilter.ALL ||
                    (MusicPlaylists.key(it) in pins) == (mode == PlaylistFilter.MUSIC) }
                .groupingBy(::parent).eachCount()
            for (folder in ordered) {
                val count = counts[folder.uid] ?: 0
                if ((mode == PlaylistFilter.ALL || count > 0) && folder.name.contains(query, true)) {
                    addRow(folder, context.getString(R.string.playlist_folder_row, folder.name, count), false)
                }
            }
        }
        setSelecting(selecting)
        adapter.setHeader(header.takeIf { it.isNotEmpty() })
        return header.isNotEmpty()
    }

    class Target(val binding: ItemPlaylistFolderBinding, val id: Long, val name: String) {
        val row get() = binding.root
        private val label = binding.folderName.text

        fun highlight(color: Int) {
            row.setBackgroundColor(color)
            if (id == 0L) binding.folderName.setText(R.string.playlist_folder_move_out)
        }

        fun clear() {
            row.background = null
            if (id == 0L) binding.folderName.text = label
        }
    }

    private fun addRow(folder: PlaylistFolder, label: String, up: Boolean) {
        val row = ItemPlaylistFolderBinding.inflate(inflater, header, true)
        row.folderName.apply {
            text = label
            if (up) setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_arrow_back, 0, 0, 0)
            setOnClickListener { open(if (up) 0 else folder.uid) }
            setOnLongClickListener { manage(folder); true }
        }
        targets += if (up) Target(row, 0, context.getString(R.string.tab_bookmarks))
            else Target(row, folder.uid, folder.name)
        row.folderMenu.contentDescription = context.getString(R.string.playlist_folder_options, folder.name)
        row.folderMenu.setOnClickListener { manage(folder) }
    }

    fun hasTargets() = targets.isNotEmpty()

    // All folder rows share a single full-width RecyclerView header.
    fun targetAt(x: Float, y: Float): Target? {
        if (header.parent !== list || x < header.x || x >= header.x + header.width ||
            y < 0 || y >= list.height
        ) return null
        val localY = y - header.y
        return targets.firstOrNull { localY >= it.row.y && localY < it.row.y + it.row.height }
    }

    fun drop(item: PlaylistLocalItem, target: Target) {
        val from = parent(item)
        if (from != currentId || from == target.id) return
        val localIds = listOfNotNull((item as? PlaylistMetadataEntry)?.uid)
        val remoteIds = listOfNotNull((item as? PlaylistRemoteEntity)?.uid)
        val destination = target.id.takeUnless { it == 0L }
        write({
            Snackbar.make(list, context.getString(R.string.playlist_folder_moved, target.name),
                Snackbar.LENGTH_LONG).setActionTextColor(Color.YELLOW).setAction(R.string.undo) {
                if (parent(item) == target.id && (from == 0L || folders.any { it.uid == from })) {
                    write(null) { dao.move(from.takeUnless { it == 0L }, localIds, remoteIds) }
                }
            }.show()
        }) { dao.move(destination, localIds, remoteIds) }
    }

    private fun manage(folder: PlaylistFolder) {
        val options = arrayOf(context.getString(R.string.rename), context.getString(R.string.playlist_folder_delete))
        AlertDialog.Builder(context).setTitle(folder.name).setItems(options) { _, index ->
            if (index == 0) edit(folder, emptyList(), null)
            else AlertDialog.Builder(context)
                .setMessage(context.getString(R.string.playlist_folder_confirm, folder.name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete) { _, _ -> write(null) { dao.delete(folder.uid) } }
                .show()
        }.show()
    }

    fun create(done: Runnable) = edit(null, emptyList(), done)

    private fun edit(folder: PlaylistFolder?, items: List<LocalItem>, done: Runnable?) {
        val binding = DialogEditTextBinding.inflate(inflater)
        val input = binding.dialogEditText
        input.setHint(R.string.playlist_folder_name)
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.setText(folder?.name.orEmpty())
        input.selectAll()
        val dialog = AlertDialog.Builder(context)
            .setTitle(if (folder == null) R.string.playlist_folder_new else R.string.rename)
            .setView(binding.root)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(if (folder == null) R.string.create else R.string.rename, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty()) {
                input.error = context.getString(R.string.playlist_folder_name)
            } else if (folders.any { it.uid != folder?.uid && it.name.equals(name, true) }) {
                input.error = context.getString(R.string.playlist_folder_duplicate)
            } else {
                val localIds = items.filterIsInstance<PlaylistMetadataEntry>().map { it.uid }
                val remoteIds = items.filterIsInstance<PlaylistRemoteEntity>().map { it.uid }
                write(done) {
                    if (folder == null) dao.create(name, localIds, remoteIds) else dao.rename(folder.uid, name)
                }
                dialog.dismiss()
            }
        }
    }

    fun move(selection: List<LocalItem>, done: Runnable?) {
        val items = selection.filterIsInstance<PlaylistLocalItem>()
        if (items.isEmpty()) return
        val destinations = ordered.filter { f -> items.any { parent(it) != f.uid } }
        val labels = destinations.map { it.name }.toMutableList()
        if (items.any { parent(it) != 0L }) labels.add(context.getString(R.string.playlist_folder_root))
        labels.add(context.getString(R.string.playlist_folder_new))
        AlertDialog.Builder(context).setTitle(R.string.playlist_folder_move)
            .setItems(labels.toTypedArray()) { _, index ->
                if (index == labels.lastIndex) edit(null, items, done)
                else {
                    val target = destinations.getOrNull(index)?.uid
                    val localIds = items.filterIsInstance<PlaylistMetadataEntry>().map { it.uid }
                    val remoteIds = items.filterIsInstance<PlaylistRemoteEntity>().map { it.uid }
                    write(done) { dao.move(target, localIds, remoteIds) }
                }
            }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun write(done: Runnable?, action: () -> Unit) {
        disposables.add(Completable.fromAction { action() }.subscribeOn(Schedulers.io())
            .cache().observeOn(AndroidSchedulers.mainThread())
            .subscribe({ done?.run() }, failure::accept))
    }
}
