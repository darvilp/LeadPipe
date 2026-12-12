package org.schabi.newpipe.player.mediabrowser

import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat.BrowserRoot
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.subjects.SingleSubject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.database.playlist.model.PlaylistStreamEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.SerializedCache
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MusicBrowserTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val starts = ConcurrentLinkedQueue<Intent>()
    private val context = object : ContextWrapper(instrumentation.targetContext) {
        override fun getSharedPreferences(name: String?, mode: Int) =
            baseContext.getSharedPreferences("music-browser-test", mode)

        override fun startForegroundService(service: Intent): ComponentName? = startService(service)
        override fun startService(service: Intent): ComponentName? {
            starts.add(service)
            return null
        }
    }
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val changes = ConcurrentLinkedQueue<String>()
    private val browser = MediaBrowserImpl(context, { changes.add(it) }, db)
    private val slowSearch = SingleSubject.create<List<StreamInfoItem>>()
    private val track = StreamInfoItem(
        ServiceList.YouTube.serviceId, "https://music.youtube.com/watch?v=bbbbBBBBbbb",
        "Test song", StreamType.AUDIO_STREAM,
    )
    private val preparer = MediaBrowserPlaybackPreparer(
        context, { error, _ -> throw AssertionError(error) }, {}, {},
        { query -> if (query == "slow") slowSearch else Single.just(listOf(track)) }, db,
    )

    @After
    fun close() {
        browser.dispose()
        preparer.dispose()
        MusicPlaylists.save(context, emptyList())
        db.close()
    }

    private fun children(id: String) = browser.onLoadChildren(id).timeout(5, TimeUnit.SECONDS).blockingGet()

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (System.nanoTime() < deadline) {
            instrumentation.waitForIdleSync()
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("Timed out waiting for media browser")
    }

    private fun startedQueue(): PlayQueue {
        await { starts.isNotEmpty() }
        val key = checkNotNull(starts.remove().getStringExtra(PlayerIntentConstants.PLAY_QUEUE_KEY))
        return checkNotNull(SerializedCache.getInstance().take(key, PlayQueue::class.java))
    }

    @Test
    fun pinsArePlayableSuggestionsAndStayBrowsableAcrossEdits() {
        val local = db.playlistDAO().insert(PlaylistEntity("Local", "", 2))
        val remote = PlaylistRemoteEntity(0, "Remote", "https://example.org/list", "", "Artist", 3L)
        val remoteId = db.playlistRemoteDAO().insert(remote)
        assertEquals(local, remoteId)
        val stream = db.streamDAO().insert(StreamEntity(
            serviceId = 0, url = "https://example.org/track", title = "Song",
            streamType = StreamType.AUDIO_STREAM, duration = 60, uploader = "Artist",
        ))
        db.playlistStreamDAO().insert(PlaylistStreamEntity(local, stream, 0))
        val lists = MusicPlaylists.observe(context, db).blockingFirst().all
        assertEquals(listOf(ID_BOOKMARKS, ID_HISTORY), children(ID_ROOT).map { it.mediaId })
        instrumentation.runOnMainSync { MusicPlaylists.save(context, lists.filterNot { it is PlaylistRemoteEntity }) }
        await { children(ID_ROOT).first().mediaId == ID_MUSIC }
        val hints = Bundle().apply { putBoolean(BrowserRoot.EXTRA_SUGGESTED, true) }
        val suggested = browser.onGetRoot("car", 0, hints).rootId
        assertEquals(ID_MUSIC, suggested)
        val shortcut = children(suggested).single()
        assertTrue(shortcut.isPlayable)
        assertEquals(listOf(ID_BOOKMARKS, ID_LOCAL, local.toString(), ID_PLAY_ALL),
            Uri.parse(shortcut.mediaId).pathSegments)
        val playlists = children(ID_BOOKMARKS)
        assertTrue(playlists.all { it.isBrowsable })
        assertEquals(listOf("Local", "Remote"), playlists.map { it.description.title.toString() })
        val firstTrack = children(playlists.first().mediaId!!).first()
        assertTrue(firstTrack.mediaId != shortcut.mediaId)
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(shortcut.mediaId!!, false, null) }
        assertTrue(starts.isEmpty())
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(shortcut.mediaId!!, true, null) }
        val queue = startedQueue()
        assertTrue(queue.isMusicMode)
        assertEquals("Song", queue.item?.title)
        queue.dispose()

        instrumentation.runOnMainSync { MusicPlaylists.save(context, lists) }
        await { children(ID_MUSIC).size == 2 }
        db.playlistDAO().deletePlaylist(local)
        await { children(ID_MUSIC).size == 1 }
        assertEquals("Remote", children(ID_MUSIC).single().description.title)
        instrumentation.runOnMainSync { MusicPlaylists.save(context, emptyList()) }
        await { children(ID_ROOT).first().mediaId == ID_BOOKMARKS }
        assertTrue(changes.containsAll(listOf(ID_ROOT, ID_BOOKMARKS, ID_MUSIC)))
        assertTrue(starts.isEmpty())
    }

    @Test
    fun explicitSongRequestWinsOverOlderLookupAndPrepareNeverPlays() {
        val result = browser.search("  song  ") { query ->
            assertEquals("song", query)
            Single.just(listOf(track))
        }.blockingGet().single()
        assertTrue(starts.isEmpty())
        assertTrue(result.isPlayable)
        val url = Uri.parse(result.mediaId).getQueryParameter(ID_URL)
        assertEquals("https://www.youtube.com/watch?v=bbbbBBBBbbb", url)
        assertTrue(preparer.supportedPrepareActions and PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH != 0L)
        instrumentation.runOnMainSync {
            preparer.onPrepareFromSearch("song", false, null)
            preparer.onPrepareFromSearch("  ", true, null)
            preparer.onPrepareFromSearch("slow", true, null)
        }
        await { slowSearch.hasObservers() }
        assertTrue(starts.isEmpty())
        instrumentation.runOnMainSync { preparer.onPrepareFromSearch("song", true, null) }
        assertTrue(!slowSearch.hasObservers())
        slowSearch.onSuccess(listOf(track))
        val queue = startedQueue()
        assertTrue(queue.isMusicMode)
        assertEquals(url, queue.item?.url)
        assertTrue(starts.isEmpty())
        queue.dispose()
    }
}
