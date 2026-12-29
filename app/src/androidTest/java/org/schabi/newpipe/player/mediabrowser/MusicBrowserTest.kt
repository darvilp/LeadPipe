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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.artist.Artist
import org.schabi.newpipe.database.artist.ArtistGroup
import org.schabi.newpipe.database.feed.dao.FeedOrder
import org.schabi.newpipe.database.history.model.StreamHistoryEntity
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.local.feed.FeedDisplay
import org.schabi.newpipe.player.PlayerService
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.database.playlist.model.PlaylistStreamEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.InfoItem.InfoType
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.player.playqueue.AllMusicPages
import org.schabi.newpipe.player.playqueue.MusicCursor
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.InfoCache
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.SerializedCache
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MusicBrowserTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val starts = ConcurrentLinkedQueue<Intent>()
    private val errors = ConcurrentLinkedQueue<String>()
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
    private var hasMusic = false
    private val browser = MediaBrowserImpl(context, { changes.add(it) }, db,
        Single.fromCallable { hasMusic })
    private val slowSearch = SingleSubject.create<List<StreamInfoItem>>()
    private val track = StreamInfoItem(
        ServiceList.YouTube.serviceId, "https://music.youtube.com/watch?v=bbbbBBBBbbb",
        "Test song", StreamType.AUDIO_STREAM,
    )
    private val preparer = MediaBrowserPlaybackPreparer(
        context, { error, _ -> errors.add(error) }, {}, {},
        { query -> if (query == "slow") slowSearch else Single.just(listOf(track)) }, db,
    )

    @Test
    fun subscriptionChannelPagesAreBoundedAndUseCurrentMembership() {
        val sql = db.openHelper.writableDatabase
        db.runInTransaction {
            sql.execSQL("INSERT INTO streams(uid,service_id,url,title,stream_type,duration,uploader,is_paid) " +
                "VALUES(1,0,'test','Shared','VIDEO_STREAM',120,'Source',0)")
            for (id in 1..31) {
                sql.execSQL("INSERT INTO subscriptions(uid,service_id,url,name,notification_mode) " +
                    "VALUES($id,0,'url$id','Channel $id',1)")
                sql.execSQL("INSERT INTO feed(stream_id,subscription_id) VALUES(1,$id)")
            }
        }
        val (recent, _, channels) = children(ID_SUBSCRIPTIONS)
        assertEquals(1, children(recent.mediaId!!).size)
        val page = children(channels.mediaId!!)
        assertEquals(31, page.size)
        val last = children(page.last().mediaId!!).single()
        assertTrue(page.none { it.mediaId == last.mediaId })
        assertEquals("Shared", children(last.mediaId!!).single().description.title)
        sql.execSQL("INSERT INTO subscription_mirror VALUES('other-device')")
        assertTrue(children(channels.mediaId!!).isEmpty())
        assertTrue(children(last.mediaId!!).isEmpty())
        assertTrue(children(recent.mediaId!!).isEmpty())
    }

    @Test
    fun cachedSubscriptionsFollowGroupRulesAndKeepSinglePicksInMusic() {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO subscriptions(uid, service_id, url, name, notification_mode) " +
            "VALUES(1,0,'sub','Episodes',1),(2,0,'hidden','Hidden',1)")
        sql.execSQL("INSERT INTO subscription_hidden VALUES(0,'hidden','Hidden')")
        sql.execSQL("INSERT INTO feed_group VALUES(1,'Commute',0,0,2)")
        sql.execSQL("INSERT INTO feed_group_subscription_join VALUES(1,1,1)")
        val manager = FeedDatabaseManager(db)
        fun episode(id: Int) = StreamInfoItem(0, "url$id", "Episode $id", StreamType.VIDEO_STREAM).apply {
            duration = 300
            uploaderName = "Episodes"
            uploadDate = DateWrapper(OffsetDateTime.now().minusHours(id.toLong()))
        }
        manager.upsertAll(1, listOf(episode(1), episode(2)))
        manager.upsertAll(2, listOf(episode(3)))
        sql.execSQL("INSERT INTO stream_state SELECT uid, 42000 FROM streams WHERE url='url2'")
        val prefs = context.getSharedPreferences("music-browser-test", 0)
        try {
            FeedDisplay(FeedOrder.OLDEST, 1).save(context, -1)
            FeedDisplay(FeedOrder.NEWEST, 0).save(context, 1)
            hasMusic = true
            assertEquals(listOf(ID_MUSIC, ID_BOOKMARKS, ID_HISTORY, ID_SUBSCRIPTIONS),
                children(ID_ROOT).map { it.mediaId })
            val (recent, groups, channels) = children(ID_SUBSCRIPTIONS)
            assertEquals("Episode 2", children(recent.mediaId!!).single().description.title)
            val channel = children(channels.mediaId!!).single()
            assertEquals(2, children(channel.mediaId!!).size)
            val group = children(groups.mediaId!!).single()
            val entries = children(group.mediaId!!)
            assertEquals(listOf("Episode 1", "Episode 2"), entries.drop(2).map { it.description.title })
            assertTrue(starts.isEmpty())
            val subscriptions = CarSubscriptions(context, db)
            val play = subscriptions.prepare(entries[0].mediaId!!)
            val append = subscriptions.prepare(entries[1].mediaId!!)
            val pick = subscriptions.prepare(entries.last().mediaId!!)
            assertTrue(append.getBooleanExtra(PlayerIntentConstants.ENQUEUE, false))
            assertTrue(!append.getBooleanExtra(PlayerIntentConstants.PLAY_WHEN_READY, true))
            assertTrue(pick.getBooleanExtra(PlayerIntentConstants.ENQUEUE_NEXT_AND_PLAY, false))
            for (intent in listOf(play, append, pick)) {
                assertEquals(PlayerService.PlayerType.AUDIO.ordinal,
                    intent.getIntExtra(PlayerIntentConstants.PLAYER_TYPE, -1))
                starts.add(intent)
                val queue = startedQueue()
                assertTrue(queue.isMusicMode)
                assertEquals(if (intent === pick) 1 else 2, queue.size())
                assertEquals(42000L, queue.getRecoveryPosition(queue.size() - 1))
                queue.dispose()
            }
            sql.execSQL("UPDATE feed_group_subscription_join SET content_selection_override=NULL")
            assertTrue(children(group.mediaId!!).isEmpty())
            val stale = entries.last().mediaId!!
            instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(stale, true, null) }
            await { errors.isNotEmpty() }
            errors.remove()
            assertTrue(starts.isEmpty())
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun savedMusicIsFirstEvenWithoutPinsAndBrowsingNeverStartsPlayback() {
        hasMusic = true
        assertEquals(ID_MUSIC, children(ID_ROOT).first().mediaId)
        val resume = children(ID_MUSIC).single()
        assertTrue(resume.isPlayable)
        assertEquals(ID_RESUME_MUSIC, resume.mediaId)
        assertEquals(ID_RESUME_MUSIC, children(ID_SUGGESTED).first().mediaId)
        preparer.onPrepareFromMediaId(ID_RESUME_MUSIC, false, null)
        assertTrue(starts.isEmpty())
    }

    @After
    fun close() {
        browser.dispose()
        preparer.dispose()
        MusicPlaylists.save(context, emptyList())
        db.close()
        assertTrue("Unexpected errors: $errors", errors.isEmpty())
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
    fun artistShortcutsAreLocalAndOnlyPinnedNonemptyGroupsArePlayable() {
        val dao = db.artistDao()
        val artist = Artist(0, "UCVUqQBZtiy34_iN0040XUkA", "Cartoons")
        dao.follow(listOf(artist, artist))
        val saved = dao.artists().blockingFirst().single()
        dao.setMembers(ArtistGroup("Driving", true), listOf(saved))
        dao.setMembers(ArtistGroup("Home"), listOf(saved))
        dao.create(ArtistGroup("Empty", true))
        await { children(ID_SUGGESTED).map { it.description.title.toString() } ==
            listOf(context.getString(R.string.all_artists), "Driving") }
        assertEquals(ID_MUSIC, children(ID_ROOT).first().mediaId)
        val shortcuts = children(ID_MUSIC)
        assertTrue(shortcuts.all { it.isPlayable })
        preparer.onPrepareFromMediaId(shortcuts.last().mediaId!!, false, null)
        assertTrue(starts.isEmpty())
        val url = ServiceList.YouTube.channelLHFactory.getUrl("channel/${artist.channel}")
        val info = ChannelInfo(0, artist.channel, url, url, "Cartoons - Topic",
            ServiceList.YouTube.channelLHFactory.fromUrl(url)).apply {
            relatedItems = listOf(StreamInfoItem(0, track.url, "Witch Doctor", StreamType.AUDIO_STREAM)
                .apply { uploaderId = artist.channel })
        }
        val cache = InfoCache.getInstance()
        cache.putInfo(0, url, info, InfoType.CHANNEL)
        try {
            instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(shortcuts.last().mediaId!!, true, null) }
            val queue = startedQueue()
            assertTrue(queue.isMusicMode && queue.hasArtistTail())
            assertEquals("Witch Doctor", queue.streams.single().title)
            queue.dispose()
        } finally {
            cache.removeInfo(0, url, InfoType.CHANNEL)
        }
        val driving = dao.groups().blockingFirst().first { it.name == "Driving" }
        val details = dao.observe(driving.id).test()
        details.awaitCount(1)
        dao.remove(driving)
        details.awaitDone(5, TimeUnit.SECONDS).assertComplete().assertNoErrors()
        assertEquals(1, details.values().count { view -> view.groups.none { it.id == driving.id } })
        assertEquals(saved, dao.artists().blockingFirst().single())
        await { children(ID_MUSIC).singleOrNull()?.mediaId == ID_ARTISTS + "0" }
        dao.unfollow(saved)
        assertTrue(dao.members().blockingFirst().isEmpty())
        await { children(ID_MUSIC).isEmpty() }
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
        assertEquals(listOf(ID_BOOKMARKS, ID_HISTORY, ID_SUBSCRIPTIONS), children(ID_ROOT).map { it.mediaId })
        instrumentation.runOnMainSync { MusicPlaylists.save(context, lists.filterNot { it is PlaylistRemoteEntity }) }
        await { children(ID_ROOT).first().mediaId == ID_MUSIC }
        val hints = Bundle().apply { putBoolean(BrowserRoot.EXTRA_SUGGESTED, true) }
        val suggested = browser.onGetRoot("car", 0, hints).rootId
        assertEquals(ID_SUGGESTED, suggested)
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
        await { children(ID_MUSIC).size == 3 }
        assertEquals(ID_ALL_MUSIC, children(ID_MUSIC).first().mediaId)
        db.playlistDAO().deletePlaylist(local)
        await { children(ID_MUSIC).size == 1 }
        assertEquals("Remote", children(ID_MUSIC).single().description.title)
        instrumentation.runOnMainSync { MusicPlaylists.save(context, emptyList()) }
        await { children(ID_ROOT).first().mediaId == ID_BOOKMARKS }
        assertTrue(changes.containsAll(listOf(ID_ROOT, ID_BOOKMARKS, ID_MUSIC)))
        assertTrue(starts.isEmpty())
    }

    @Test
    fun switchingOnePlaylistUpdatesAutoWithoutChangingOtherPinsOrStartingPlayback() {
        val localId = db.playlistDAO().insert(PlaylistEntity("Road", "", 0))
        val remoteId = db.playlistRemoteDAO().insert(
            PlaylistRemoteEntity(
                0, "Izintandokazi", "https://www.youtube.com/playlist?list=FLfixture123", "", "Artist", 2L,
            ),
        )
        assertEquals(localId, remoteId)
        val stream = db.streamDAO().insert(StreamEntity(
            serviceId = 0, url = track.url, title = "Song",
            streamType = StreamType.AUDIO_STREAM, duration = 60, uploader = "Artist",
        ))
        db.playlistStreamDAO().insert(PlaylistStreamEntity(localId, stream, 0))
        val lists = MusicPlaylists.observe(context, db).blockingFirst().all
        val local = lists.single { it !is PlaylistRemoteEntity }
        val remote = lists.single { it is PlaylistRemoteEntity }
        instrumentation.runOnMainSync { MusicPlaylists.toggle(context, local) }
        await { children(ID_MUSIC).singleOrNull()?.description?.title == "Road" }
        instrumentation.runOnMainSync { MusicPlaylists.toggle(context, remote) }
        await { children(ID_MUSIC).size == 3 }
        assertEquals(ID_ALL_MUSIC, children(ID_SUGGESTED).first().mediaId)
        instrumentation.runOnMainSync { MusicPlaylists.toggle(context, local) }
        await { children(ID_SUGGESTED).singleOrNull()?.description?.title == "Favorites" }
        assertEquals(listOf("Favorites", "Road"), children(ID_BOOKMARKS).map { it.description.title })
        instrumentation.runOnMainSync { MusicPlaylists.toggle(context, remote) }
        await { children(ID_MUSIC).isEmpty() }
        assertEquals(2, children(ID_BOOKMARKS).size)
        assertTrue(starts.isEmpty())
    }

    @Test
    fun allMusicStartsWithOneLocalPageAndShuffledPagesWrapExactlyOnce() {
        val list = db.playlistDAO().insert(PlaylistEntity("Long playlist", "", 0))
        val ids = db.streamDAO().insertAll((0 until 75).map { index ->
            StreamEntity(
                serviceId = 0, url = "https://example.org/song/$index", title = "Track $index",
                streamType = StreamType.AUDIO_STREAM, duration = 60, uploader = "Artist",
            )
        })
        db.playlistStreamDAO().insertAll(ids.mapIndexed { index, id -> PlaylistStreamEntity(list, id, index) })
        val second = db.playlistDAO().insert(PlaylistEntity("Later", "", 1))
        db.playlistStreamDAO().insert(PlaylistStreamEntity(second, ids.last(), 0))
        val pins = MusicPlaylists.observe(context, db).blockingFirst().all
        instrumentation.runOnMainSync {
            MusicPlaylists.save(context, pins)
            preparer.onPrepareFromMediaId(ID_ALL_MUSIC, true, null)
        }
        val queue = startedQueue()
        assertEquals((0 until 32).map { "Track $it" }, queue.streams.map { it.title })
        assertTrue(!queue.isComplete)
        queue.dispose()

        // Choose a fixed starting point with partial pages on both sides of the wrap.
        var cursor: MusicCursor? = MusicCursor.Local(list, offset = 37, wrapAt = 37)
        val tracks = mutableListOf<String>()
        repeat(4) {
            val page = AllMusicPages.loadPage(checkNotNull(cursor), db).blockingGet()
            tracks.addAll(page.songs.map { it.name })
            cursor = page.next
        }
        assertTrue(cursor == null)
        assertEquals(((37 until 75) + (0 until 37)).map { "Track $it" }, tracks)
    }

    @Test
    fun onlinePageDefersItsContinuationAndEndlessMixStopsAtOnePage() {
        val url = "https://www.youtube.com/playlist?list=OLAK5uy_musicpages"
        val playlist = playlistInfo(url)
        playlist.relatedItems = listOf(track)
        playlist.nextPage = Page("https://example.org/next")
        val cache = InfoCache.getInstance()
        cache.putInfo(0, url, playlist, InfoType.PLAYLIST)
        try {
            val pin = MusicCursor.Remote(0, url)
            val page = AllMusicPages.loadPage(pin, db).blockingGet()
            assertEquals(1, page.songs.size)
            assertEquals(playlist.nextPage.url, (page.next as MusicCursor.Remote).page?.url)

            playlist.streamCount = ListExtractor.ITEM_COUNT_INFINITE
            val mix = AllMusicPages.loadPage(pin, db).blockingGet()
            assertEquals(1, mix.songs.size)
            assertTrue(mix.next == null)
        } finally {
            cache.removeInfo(0, url, InfoType.PLAYLIST)
        }
    }

    private fun playlistInfo(url: String) = PlaylistInfo::class.java.getDeclaredConstructor(
        Int::class.javaPrimitiveType, ListLinkHandler::class.java, String::class.java,
    ).apply { isAccessible = true }
        .newInstance(0, ServiceList.YouTube.playlistLHFactory.fromUrl(url), "Album")

    @Test
    fun allMusicResolvesCurrentPinsInSavedOrderWithoutDuplicatingTracks() {
        fun addLocal(name: String, index: Long, vararg songs: String) {
            val id = db.playlistDAO().insert(PlaylistEntity(name, "", index))
            songs.forEachIndexed { position, song ->
                val stream = db.streamDAO().insert(StreamEntity(
                    serviceId = 0, url = "https://www.youtube.com/watch?v=$song", title = song,
                    streamType = StreamType.AUDIO_STREAM, duration = 60, uploader = "Artist",
                ))
                db.playlistStreamDAO().insert(PlaylistStreamEntity(id, stream, position))
            }
        }
        addLocal("Unpinned", 0, "aaaaAAAAaaa")
        addLocal("Road", 1, "ccccCCCCccc", "bbbbBBBBbbb")
        addLocal("Empty", 3)
        val url = "https://www.youtube.com/playlist?list=OLAK5uy_allmusicfixture"
        db.playlistRemoteDAO().insert(PlaylistRemoteEntity(0, "Album", url, "", "Artist", 2L, 2L))
        val pins = MusicPlaylists.observe(context, db).blockingFirst().all.filterNot {
            it.orderingName == "Unpinned"
        }
        instrumentation.runOnMainSync { MusicPlaylists.save(context, pins) }
        await { children(ID_MUSIC).size == 3 }
        val items = children(ID_MUSIC)
        assertEquals(listOf(context.getString(R.string.all_music), "Road", "Album"),
            items.map { it.description.title })
        assertEquals(items.map { it.mediaId }, children(ID_SUGGESTED).map { it.mediaId })
        assertTrue(items.all { it.isPlayable })
        assertEquals(4, children(ID_BOOKMARKS).size)
        val action = items.first().mediaId!!
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(action, false, null) }
        assertTrue(starts.isEmpty())

        val album = playlistInfo(url)
        album.relatedItems = listOf(track, StreamInfoItem(
            0, "https://www.youtube.com/watch?v=ddddDDDDddd", "Last", StreamType.VIDEO_STREAM,
        ))
        val cache = InfoCache.getInstance()
        cache.putInfo(0, url, album, InfoType.PLAYLIST)
        try {
            instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(action, true, null) }
            val queue = startedQueue()
            assertTrue(queue.isMusicMode)
            assertEquals(listOf("ccccCCCCccc", "bbbbBBBBbbb"), queue.streams.map { it.title })
            assertTrue(!queue.isComplete)
            // Even after the phone changes its pins, this car queue continues its original plan.
            instrumentation.runOnMainSync {
                MusicPlaylists.save(context, emptyList())
                queue.fetch()
            }
            await { queue.isComplete }
            assertEquals(listOf("ccccCCCCccc", "bbbbBBBBbbb", "Last"), queue.streams.map { it.title })
            queue.dispose()
        } finally {
            cache.removeInfo(0, url, InfoType.PLAYLIST)
        }

        // A car may keep the old shortcut after its rows change.
        instrumentation.runOnMainSync { MusicPlaylists.save(context, pins.filterNot { it is PlaylistRemoteEntity }) }
        await { children(ID_MUSIC).singleOrNull()?.description?.title == "Road" }
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(action, true, null) }
        val localOnly = startedQueue()
        assertEquals(listOf("ccccCCCCccc", "bbbbBBBBbbb"), localOnly.streams.map { it.title })
        localOnly.dispose()
        instrumentation.runOnMainSync {
            MusicPlaylists.save(context, emptyList())
            preparer.onPrepareFromMediaId(action, true, null)
        }
        await { errors.isNotEmpty() }
        errors.remove()
        assertTrue(starts.isEmpty())
    }

    @Test
    fun cachedTrackFollowsPlaylistEditsAndCannotPlayADifferentSongAfterRemoval() {
        val playlist = db.playlistDAO().insert(PlaylistEntity("Road", "", 1))
        fun song(name: String) = db.streamDAO().insert(StreamEntity(
            serviceId = 0, url = "https://example.org/watch?v=$name&list=test", title = name,
            streamType = StreamType.AUDIO_STREAM, duration = 60, uploader = "Artist",
        ))
        val first = song("First")
        val second = song("Second")
        val entries = db.playlistStreamDAO()
        entries.insert(PlaylistStreamEntity(playlist, first, 0))
        entries.insert(PlaylistStreamEntity(playlist, second, 1))
        await { children(ID_BOOKMARKS).size == 1 }
        val folder = children(ID_BOOKMARKS).single().mediaId!!
        val cached = children(folder).last().mediaId!!

        entries.deleteBatch(playlist)
        entries.insert(PlaylistStreamEntity(playlist, second, 0))
        entries.insert(PlaylistStreamEntity(playlist, first, 1))
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(cached, true, null) }
        val queue = startedQueue()
        assertEquals("Second", queue.item?.title)
        assertEquals(0, queue.index)
        queue.dispose()

        entries.deleteBatch(playlist)
        entries.insert(PlaylistStreamEntity(playlist, first, 0))
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(cached, true, null) }
        await { errors.isNotEmpty() || starts.isNotEmpty() }
        assertTrue(starts.isEmpty())
        errors.remove()
        changes.clear()
        entries.deleteBatch(playlist)
        await { changes.contains(folder) }
        assertTrue(children(folder).isEmpty())
    }

    @Test
    fun deletedRemotePlaylistFinishesWithAnErrorAndSuggestionsStayUsable() {
        val remote = PlaylistRemoteEntity(0, "Remote", "https://example.org/list", "", "Artist", 3L)
        val id = db.playlistRemoteDAO().insert(remote)
        val lists = MusicPlaylists.observe(context, db).blockingFirst().all
        instrumentation.runOnMainSync { MusicPlaylists.save(context, lists) }
        val hints = Bundle().apply { putBoolean(BrowserRoot.EXTRA_SUGGESTED, true) }
        val suggested = browser.onGetRoot("car", 0, hints).rootId
        await { children(suggested).singleOrNull()?.isPlayable == true }
        val shortcut = children(suggested).single().mediaId!!
        val folder = children(ID_BOOKMARKS).single().mediaId!!
        db.playlistRemoteDAO().deletePlaylist(id)
        await { children(ID_BOOKMARKS).isEmpty() }
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(shortcut, true, null) }
        await { errors.isNotEmpty() }
        errors.remove()
        assertTrue(starts.isEmpty())
        browser.onLoadChildren(folder).test().awaitDone(5, TimeUnit.SECONDS).assertError { true }
        assertEquals(listOf(ID_BOOKMARKS, ID_HISTORY), children(suggested).map { it.mediaId })
    }

    @Test
    fun historyWithoutArtworkPlaysTheSelectedTrackOnce() {
        val id = db.streamDAO().insert(StreamEntity(
            serviceId = 0, url = "https://example.org/repeated", title = "Repeated",
            streamType = StreamType.AUDIO_STREAM, duration = 60, uploader = "Artist",
        ))
        val now = OffsetDateTime.now()
        db.streamHistoryDAO().insert(StreamHistoryEntity(id, now.minusDays(1), 1))
        db.streamHistoryDAO().insert(StreamHistoryEntity(id, now, 1))
        val item = children(ID_HISTORY).single()
        assertEquals("Repeated", item.description.title)
        assertEquals(null, item.description.iconUri)
        instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(item.mediaId!!, true, null) }
        val queue = startedQueue()
        assertEquals("Repeated", queue.item?.title)
        assertEquals(1, queue.size())
        queue.dispose()
    }

    @Test
    fun malformedMediaIdsFailWithoutStartingPlayback() {
        browser.onLoadChildren("playlists/local/invalid").test().assertError { true }
        for (id in listOf("history/invalid", "$ID_ROOT/music/unknown", "item/unknown/0?url=x", "item/stream/invalid?url=x",
            "item/stream/-1?url=x", "playlists/url/-1?url=x")) {
            instrumentation.runOnMainSync { preparer.onPrepareFromMediaId(id, true, null) }
            await { errors.isNotEmpty() }
            errors.remove()
        }
        assertTrue(starts.isEmpty())
    }

    @Test
    fun songSearchKeepsArtistAndCoverAndAddsAvailablePlayCount() {
        track.uploaderName = "Cartoons"
        track.thumbnailUrl = "https://yt3.googleusercontent.com/cover=w480-h480"
        fun result() = browser.search("song") { Single.just(listOf(track)) }
            .blockingGet().single().description
        assertNull(result().description)
        track.viewCount = 5_600_000L
        val song = result()
        assertEquals("Cartoons", song.subtitle)
        assertEquals(track.thumbnailUrl, song.iconUri.toString())
        assertEquals(context.resources.getQuantityString(R.plurals.plays, 5_600_000,
            Localization.shortCount(context, track.viewCount)), song.description)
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
