package org.schabi.newpipe.database.artist

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import io.reactivex.rxjava3.core.Flowable
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.player.music.MusicRecommendations

@Entity(tableName = "music_artists", indices = [Index("service", "channel", unique = true)])
data class Artist(
    val service: Int,
    val channel: String,
    val name: String,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
) {
    companion object {
        private val channelId = Regex("UC[a-zA-Z0-9_-]{22}")

        fun fromChannel(service: Int, url: String, name: String, topicOnly: Boolean = false): Artist? {
            if (service != ServiceList.YouTube.serviceId) return null
            val id = url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
            val display = MusicRecommendations.artistName(name)
            if (!channelId.matches(id) || display.isBlank() ||
                (topicOnly && display == name.trim())
            ) return null
            return Artist(service, id, display)
        }
    }
}

@Entity(tableName = "artist_groups")
data class ArtistGroup(
    val name: String,
    val pinned: Boolean = false,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)

@Entity(
    tableName = "artist_members",
    primaryKeys = ["groupId", "artistId"],
    indices = [Index("artistId")],
    foreignKeys = [
        ForeignKey(ArtistGroup::class, ["id"], ["groupId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(Artist::class, ["id"], ["artistId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ArtistMember(val groupId: Long, val artistId: Long, val position: Int)

data class ArtistLibrary(
    val artists: List<Artist>,
    val groups: List<ArtistGroup>,
    val members: List<ArtistMember>,
) {
    private val byId = artists.associateBy { it.id }
    private val byGroup = members.groupBy { it.groupId }
    fun selection(groupId: Long?): List<Artist> = if (groupId == null) artists
        else byGroup[groupId].orEmpty().mapNotNull { byId[it.artistId] }
}

@Dao
abstract class ArtistDao {
    // Android Auto only needs to know which shortcuts are playable while browsing.
    @Query("""SELECT 0 AS id, '' AS name, 0 AS pinned WHERE EXISTS (SELECT 1 FROM music_artists)
        UNION ALL SELECT id, name, pinned FROM artist_groups WHERE pinned = 1 AND EXISTS
        (SELECT 1 FROM artist_members WHERE groupId = artist_groups.id)
        ORDER BY name COLLATE NOCASE""")
    abstract fun shortcuts(): Flowable<List<ArtistGroup>>

    @Query("SELECT * FROM music_artists ORDER BY name COLLATE NOCASE, id")
    abstract fun artists(): Flowable<List<Artist>>

    @Query("SELECT * FROM artist_groups ORDER BY name COLLATE NOCASE, id")
    abstract fun groups(): Flowable<List<ArtistGroup>>

    @Query("SELECT * FROM artist_members ORDER BY position")
    abstract fun members(): Flowable<List<ArtistMember>>

    fun observe(groupId: Long? = null): Flowable<ArtistLibrary> =
        Flowable.combineLatest(artists(), groups(), members(), ::ArtistLibrary)
            .distinctUntilChanged()
            // A cascading membership delete can emit several snapshots. Close a group only once.
            .takeUntil { library -> groupId != null && library.groups.none { it.id == groupId } }

    @Query("SELECT * FROM music_artists WHERE service = :service AND channel = :channel")
    abstract fun followed(service: Int, channel: String): Flowable<List<Artist>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun follow(artists: List<Artist>)

    @Delete
    abstract fun unfollow(artist: Artist)

    @Insert
    abstract fun create(group: ArtistGroup): Long

    @Update
    abstract fun update(group: ArtistGroup)

    @Delete
    abstract fun remove(group: ArtistGroup)

    @Query("DELETE FROM artist_members WHERE groupId = :id")
    protected abstract fun clearMembers(id: Long)

    @Insert
    protected abstract fun insertMembers(members: List<ArtistMember>)

    @Transaction
    open fun setMembers(group: ArtistGroup, artists: List<Artist>) {
        val id = if (group.id == 0L) create(group) else group.id
        clearMembers(id)
        insertMembers(artists.distinctBy { it.id }.mapIndexed { index, artist ->
            ArtistMember(id, artist.id, index)
        })
    }
}
