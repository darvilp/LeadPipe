package org.schabi.newpipe.database.playlist

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistStreamEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType

@RunWith(AndroidJUnit4::class)
class PlaylistStreamDaoTest {
    @Test
    fun duplicateMetadataIncludesEveryEmptyPlaylist() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val playlists = db.playlistDAO()
            val last = playlists.insert(PlaylistEntity("Last", "", 2))
            val middle = playlists.insert(PlaylistEntity("Middle", "", 1))
            val first = playlists.insert(PlaylistEntity("First", "", 0))
            val stream = StreamEntity(
                serviceId = 0, url = "https://example.org/watch/1", title = "One",
                streamType = StreamType.VIDEO_STREAM, duration = 60, uploader = "User"
            )
            val targetId = db.streamDAO().insert(stream)
            val otherId = db.streamDAO().insert(stream.copy(url = "https://example.org/watch/2"))
            val entries = db.playlistStreamDAO()
            entries.insertAll(
                PlaylistStreamEntity(middle, targetId, 0),
                PlaylistStreamEntity(middle, otherId, 1),
                PlaylistStreamEntity(middle, targetId, 2)
            )

            val rows = entries.getPlaylistDuplicatesMetadata(stream.url).blockingFirst()

            assertEquals(
                listOf(Triple(first, 0L, 0L), Triple(middle, 3L, 2L), Triple(last, 0L, 0L)),
                rows.map { Triple(it.uid, it.streamCount, it.timesStreamIsContained) }
            )
        } finally {
            db.close()
        }
    }
}
