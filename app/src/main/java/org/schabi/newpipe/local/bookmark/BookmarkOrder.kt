package org.schabi.newpipe.local.bookmark

import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity

/** One complete list from Room. Local and remote bookmarks can have the same numeric ID. */
internal class BookmarkOrder(private val db: AppDatabase, rows: List<PlaylistLocalItem>) {
    private data class Key(val id: Long, val remote: Boolean)

    private fun key(item: LocalItem) = when (item) {
        is PlaylistMetadataEntry -> Key(item.uid, false)
        is PlaylistRemoteEntity -> Key(item.uid, true)
        else -> error("Unexpected bookmark type")
    }

    // After construction only the database's serial transaction executor accesses this map.
    private var saved = rows.associate { key(it) to it.displayIndex }
    val needsNormalization = rows.withIndex().any { (i, item) -> item.displayIndex != i.toLong() }

    init {
        // Sort modes use this in-memory index even before a new bookmark has been saved.
        renumber(rows)
    }

    private fun renumber(items: List<LocalItem>) {
        items.forEachIndexed { index, item ->
            when (item) {
                is PlaylistMetadataEntry -> item.displayIndex = index.toLong()
                is PlaylistRemoteEntity -> item.displayIndex = index.toLong()
            }
        }
    }

    /** Capture the full unfiltered order now, before the user can move another row. */
    fun save(items: List<LocalItem>): Completable {
        renumber(items)
        val next = items.withIndex().associate { (i, item) -> key(item) to i.toLong() }
        return Completable.fromAction {
            db.runInTransaction {
                val local = db.playlistDAO()
                val remote = db.playlistRemoteDAO()
                for ((key, index) in saved) {
                    val position = next[key]
                    if (position == null) {
                        if (key.remote) remote.deletePlaylist(key.id) else local.deletePlaylist(key.id)
                    } else if (position != index) {
                        if (key.remote) remote.setDisplayIndex(key.id, position)
                        else local.setDisplayIndex(key.id, position)
                    }
                }
            }
            // A Room emission can arrive while edits are dirty and be intentionally ignored.
            // Advance the baseline only after both tables commit, even in that case.
            saved = next
        }.subscribeOn(Schedulers.from(db.transactionExecutor))
            .cache() // A save requested by onPause must survive disposal of the view's listener.
    }
}
