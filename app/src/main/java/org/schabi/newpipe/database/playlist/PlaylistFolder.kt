package org.schabi.newpipe.database.playlist

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import io.reactivex.rxjava3.core.Flowable
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity

@Entity(tableName = "playlist_folders", indices = [Index(value = ["name"], unique = true)])
data class PlaylistFolder(
    @PrimaryKey(autoGenerate = true) val uid: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String
)

// Local and remote bookmarks have independent IDs. The primary key keeps each bookmark
// in at most one folder. Cascades remove only membership, in either direction.
@Entity(
    tableName = "playlist_folder_local",
    foreignKeys = [
        ForeignKey(entity = PlaylistEntity::class, parentColumns = ["uid"],
            childColumns = ["playlist"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PlaylistFolder::class, parentColumns = ["uid"],
            childColumns = ["folder"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("folder")]
)
data class LocalMembership(@PrimaryKey val playlist: Long, val folder: Long)

@Entity(
    tableName = "playlist_folder_remote",
    foreignKeys = [
        ForeignKey(entity = PlaylistRemoteEntity::class, parentColumns = ["uid"],
            childColumns = ["playlist"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PlaylistFolder::class, parentColumns = ["uid"],
            childColumns = ["folder"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("folder")]
)
data class RemoteMembership(@PrimaryKey val playlist: Long, val folder: Long)

data class FolderContents(
    @Embedded val folder: PlaylistFolder,
    @Relation(parentColumn = "uid", entityColumn = "folder", entity = LocalMembership::class,
        projection = ["playlist"]) val local: List<Long>,
    @Relation(parentColumn = "uid", entityColumn = "folder", entity = RemoteMembership::class,
        projection = ["playlist"]) val remote: List<Long>
)

@Dao
abstract class PlaylistFolderDao {
    @Transaction
    @Query("SELECT * FROM playlist_folders ORDER BY uid")
    abstract fun observe(): Flowable<List<FolderContents>>

    @Insert
    protected abstract fun insert(folder: PlaylistFolder): Long

    @Query("UPDATE playlist_folders SET name = :name WHERE uid = :id")
    protected abstract fun update(id: Long, name: String)

    @Query("DELETE FROM playlist_folders WHERE uid = :id")
    abstract fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract fun putLocal(items: List<LocalMembership>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract fun putRemote(items: List<RemoteMembership>)

    @Query("DELETE FROM playlist_folder_local WHERE playlist IN (:ids)")
    protected abstract fun removeLocal(ids: List<Long>)

    @Query("DELETE FROM playlist_folder_remote WHERE playlist IN (:ids)")
    protected abstract fun removeRemote(ids: List<Long>)

    fun rename(id: Long, name: String) {
        require(name.isNotBlank())
        update(id, name.trim())
    }

    @Transaction
    open fun create(name: String, local: List<Long>, remote: List<Long>): Long {
        require(name.isNotBlank())
        val folder = insert(PlaylistFolder(name = name.trim()))
        move(folder, local, remote)
        return folder
    }

    @Transaction
    open fun move(folder: Long?, local: List<Long>, remote: List<Long>) {
        if (folder == null) {
            local.chunked(900).forEach(::removeLocal)
            remote.chunked(900).forEach(::removeRemote)
        } else {
            putLocal(local.map { LocalMembership(it, folder) })
            putRemote(remote.map { RemoteMembership(it, folder) })
        }
    }
}
