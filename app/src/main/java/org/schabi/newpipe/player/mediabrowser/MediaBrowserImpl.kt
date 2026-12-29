package org.schabi.newpipe.player.mediabrowser

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.media.MediaBrowserServiceCompat
import androidx.media.MediaBrowserServiceCompat.Result
import androidx.media.utils.MediaConstants
import androidx.preference.PreferenceManager
import androidx.room.rxjava3.createFlowable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import io.reactivex.rxjava3.disposables.CompositeDisposable
import org.schabi.newpipe.MainActivity.DEBUG
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.artist.ArtistGroup
import org.schabi.newpipe.database.history.model.StreamHistoryEntity.STREAM_HISTORY_TABLE
import org.schabi.newpipe.database.history.model.StreamHistoryEntry
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.database.playlist.model.PlaylistStreamEntity.PLAYLIST_STREAM_JOIN_TABLE
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.local.feed.FeedDisplay
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import org.schabi.newpipe.local.playlist.RemotePlaylistManager
import org.schabi.newpipe.player.playqueue.DurableQueueStore
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.player.music.MusicRecommendations
import org.schabi.newpipe.util.ExtractorHelper
import org.schabi.newpipe.util.Localization
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

/**
 * This class is used to cleanly separate the Service implementation (in
 * [org.schabi.newpipe.player.PlayerService]) and the media browser implementation (in this file).
 *
 * @param notifyChildrenChanged takes the parent id of the children that changed
 */
class MediaBrowserImpl @JvmOverloads constructor(
    private val context: Context,
    notifyChildrenChanged: Consumer<String>, // parentId
    private val database: AppDatabase = NewPipeDatabase.getInstance(context),
    private val savedMusic: Single<Boolean> = DurableQueueStore.hasMusic(context),
) {
    private val playlists = MusicPlaylists.observe(context, database).replay(1).refCount()
    private val artists = database.artistDao().shortcuts().distinctUntilChanged().replay(1).refCount()
    private val disposables = CompositeDisposable()
    private val subscriptionFolders = ConcurrentHashMap.newKeySet<String>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    private val feedPreferences = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == context.getString(R.string.feed_show_played_items_key) ||
            FeedDisplay.isDisplayKey(key)
        ) subscriptionFolders.forEach(notifyChildrenChanged::accept)
    }
    private val localFolders = ConcurrentHashMap.newKeySet<String>()
    private val remoteFolders = ConcurrentHashMap.newKeySet<String>()

    init {
        // this will listen to changes in the bookmarks until this MediaBrowserImpl is dispose()d
        disposables.add(DurableQueueStore.changes().filter { it }.subscribe {
            notifyChildrenChanged.accept(ID_ROOT)
            notifyChildrenChanged.accept(ID_SUGGESTED)
            notifyChildrenChanged.accept(ID_MUSIC)
        })
        disposables.add(artists.skip(1).subscribe({
            notifyChildrenChanged.accept(ID_ROOT)
            notifyChildrenChanged.accept(ID_SUGGESTED)
            notifyChildrenChanged.accept(ID_MUSIC)
        }, { Log.e(TAG, "Cannot observe artist groups", it) }))
        var hadPins = false
        disposables.add(
            playlists.subscribe({
                val hasPins = it.playablePins.isNotEmpty()
                if (hadPins != hasPins) notifyChildrenChanged.accept(ID_ROOT)
                hadPins = hasPins
                notifyChildrenChanged.accept(ID_SUGGESTED)
                notifyChildrenChanged.accept(ID_MUSIC)
                notifyChildrenChanged.accept(ID_BOOKMARKS)
            }, { Log.e(TAG, "Cannot observe playlists", it) })
        )
        
        // Listen for invalidations without materializing the entire library at service startup.
        // Refresh previously opened folders even when their last track has been removed.
        prefs.registerOnSharedPreferenceChangeListener(feedPreferences)
        disposables.add(createFlowable(database, "feed", "feed_group", "feed_group_subscription_join",
            "subscriptions", "subscription_hidden", "subscription_memberships", "subscription_mirror",
            "stream_state", STREAM_HISTORY_TABLE, StreamEntity.STREAM_TABLE)
            .skip(1).debounce(1, TimeUnit.SECONDS)
            .subscribe { subscriptionFolders.forEach(notifyChildrenChanged::accept) })
        disposables.add(createFlowable(database, STREAM_HISTORY_TABLE, StreamEntity.STREAM_TABLE)
            .skip(1).subscribe { notifyChildrenChanged.accept(ID_HISTORY) })
        disposables.add(createFlowable(database, PLAYLIST_STREAM_JOIN_TABLE)
            .skip(1).subscribe { localFolders.forEach(notifyChildrenChanged::accept) })
        disposables.add(createFlowable(database, PlaylistRemoteEntity.REMOTE_PLAYLIST_TABLE)
            .skip(1).subscribe { remoteFolders.forEach(notifyChildrenChanged::accept) })
    }

    //region Cleanup
    fun dispose() {
        prefs.unregisterOnSharedPreferenceChangeListener(feedPreferences)
        disposables.dispose()
    }
    //endregion

    //region onGetRoot
    fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): MediaBrowserServiceCompat.BrowserRoot {
        if (DEBUG) {
            Log.d(TAG, "onGetRoot($clientPackageName, $clientUid, $rootHints)")
        }

        val extras = Bundle()
        extras.putBoolean(
            MediaConstants.BROWSER_SERVICE_EXTRAS_KEY_SEARCH_SUPPORTED, true
        )
        val suggested = rootHints?.getBoolean(MediaBrowserServiceCompat.BrowserRoot.EXTRA_SUGGESTED) == true
        // The client keeps its root for the whole connection, even as pins change.
        val root = if (suggested) ID_SUGGESTED else ID_ROOT
        return MediaBrowserServiceCompat.BrowserRoot(root, extras)
    }
    //endregion

    //region onLoadChildren
    fun onLoadChildren(parentId: String, result: Result<List<MediaBrowserCompat.MediaItem>>) {
        if (DEBUG) {
            Log.d(TAG, "onLoadChildren($parentId)")
        }

        sendResult(result, onLoadChildren(parentId))
    }

    internal fun onLoadChildren(parentId: String): Single<List<MediaBrowserCompat.MediaItem>> {
        try {
            val parentIdUri = Uri.parse(parentId)
            val path = ArrayList(parentIdUri.pathSegments)

            if (path.isEmpty() || parentId == ID_SUGGESTED) {
                return Single.zip(playlists.firstOrError(), savedMusic, artists.firstOrError()) { lists, saved, groups ->
                    val pins = lists.playablePins
                    if (parentId == ID_SUGGESTED && (saved || pins.isNotEmpty() || groups.isNotEmpty())) {
                        return@zip musicItems(pins, saved, groups)
                    }
                    buildList {
                        if (saved || pins.isNotEmpty() || groups.isNotEmpty()) {
                            add(createMenuItem(ID_MUSIC, context.getString(R.string.music_tab),
                                R.drawable.ic_music_note))
                        }
                        add(createMenuItem(ID_BOOKMARKS, context.getString(R.string.playlists),
                            R.drawable.ic_bookmark_white))
                        add(createMenuItem(ID_HISTORY, context.getString(R.string.action_history),
                            R.drawable.ic_history_white))
                        if (parentId != ID_SUGGESTED) {
                            add(createMenuItem(ID_SUBSCRIPTIONS, context.getString(R.string.tab_subscriptions),
                                R.drawable.ic_subscriptions))
                        }
                    }
                }
            }

            when (/*val uriType = */path.removeAt(0)) {
                ID_SUBSCRIPTIONS -> return Single.fromCallable {
                    CarSubscriptions(context, database).browse(parentId, ::createMenuItem).also {
                        subscriptionFolders.add(parentId)
                    }
                }.subscribeOn(Schedulers.io())
                ID_MUSIC -> {
                    if (path.isNotEmpty()) throw parseError(parentId)
                    return Single.zip(playlists.firstOrError(), savedMusic, artists.firstOrError()) { lists, saved, groups ->
                        musicItems(lists.playablePins, saved, groups)
                    }
                }
                ID_BOOKMARKS -> {
                    if (path.isEmpty()) {
                        return populateBookmarks()
                    }
                    if (path.size == 2) {
                        val localOrRemote = path[0]
                        val playlistId = path[1].toLongOrNull() ?: throw parseError(parentId)
                        if (localOrRemote == ID_LOCAL) {
                            localFolders.add(parentId)
                            return populateLocalPlaylist(playlistId)
                        } else if (localOrRemote == ID_REMOTE) {
                            remoteFolders.add(parentId)
                            return populateRemotePlaylist(playlistId)
                        }
                    }
                    Log.w(TAG, "Unknown playlist URI: $parentId")
                    throw parseError(parentId)
                }

                ID_HISTORY -> return populateHistory()

                else -> throw parseError(parentId)
            }
        } catch (e: ContentNotAvailableException) {
            return Single.error(e)
        }
    }

    private fun musicItems(pins: List<PlaylistLocalItem>, saved: Boolean, groups: List<ArtistGroup>) = buildList {
        if (saved) {
            add(createMenuItem(ID_RESUME_MUSIC, context.getString(R.string.queue_resume_music),
                R.drawable.ic_play_arrow, playable = true))
        }
        if (pins.size > 1) {
            add(createMenuItem(ID_ALL_MUSIC, context.getString(R.string.all_music),
                R.drawable.ic_play_arrow, playable = true))
        }
        groups.forEach { group ->
            val title = if (group.id == 0L) context.getString(R.string.all_artists) else group.name
            add(createMenuItem(ID_ARTISTS + group.id, title, R.drawable.ic_person, playable = true))
        }
        pins.forEach { add(createPlaylistMediaItem(it, pinned = true, playAll = true)) }
    }

    private fun createMenuItem(
        mediaId: String,
        title: String,
        @DrawableRes iconResId: Int,
        playable: Boolean = false,
    ): MediaBrowserCompat.MediaItem {
        val builder = MediaDescriptionCompat.Builder()
        builder.setMediaId(mediaId)
        builder.setTitle(title)
        val resources = context.resources
        builder.setIconUri(
            Uri.Builder()
                .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
                .authority(resources.getResourcePackageName(iconResId))
                .appendPath(resources.getResourceTypeName(iconResId))
                .appendPath(resources.getResourceEntryName(iconResId))
                .build()
        )

        val extras = Bundle()
        extras.putString(
            MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE,
            context.getString(when {
                mediaId.startsWith("$ID_SUBSCRIPTIONS/") -> R.string.tab_subscriptions
                mediaId.startsWith(ID_ARTISTS) -> R.string.my_artists
                playable -> R.string.music_pinned_playlists
                else -> R.string.app_name
            })
        )
        builder.setExtras(extras)
        return MediaBrowserCompat.MediaItem(
            builder.build(),
            if (playable) MediaBrowserCompat.MediaItem.FLAG_PLAYABLE else MediaBrowserCompat.MediaItem.FLAG_BROWSABLE
        )
    }

    private fun createPlaylistMediaItem(
        playlist: PlaylistLocalItem, pinned: Boolean, playAll: Boolean = false,
    ): MediaBrowserCompat.MediaItem {
        val builder = MediaDescriptionCompat.Builder()
        val playlistId = when (playlist) {
            is PlaylistRemoteEntity -> playlist.uid
            is PlaylistMetadataEntry -> playlist.uid
            else -> throw IllegalStateException("Unknown playlist type: ${playlist::class}")
        }
        // Keep the one-tap shortcut distinct from the folder and its first track.
        val mediaId = buildLocalPlaylistItemMediaId(playlist is PlaylistRemoteEntity, playlistId)
        if (playAll) mediaId.appendPath(ID_PLAY_ALL)
        builder
            .setMediaId(mediaId.build().toString())
            .setTitle(playlist.orderingName)
            .setIconUri(playlist.thumbnailUrl?.let { Uri.parse(it) })

        val extras = Bundle()
        extras.putString(
            MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE,
            context.getString(if (pinned) R.string.music_pinned_playlists else R.string.tab_bookmarks),
        )
        builder.setExtras(extras)
        return MediaBrowserCompat.MediaItem(
            builder.build(),
            if (playAll) MediaBrowserCompat.MediaItem.FLAG_PLAYABLE else MediaBrowserCompat.MediaItem.FLAG_BROWSABLE,
        )
    }

    private fun createSongMediaItem(item: StreamInfoItem): MediaBrowserCompat.MediaItem {
        val builder = MediaDescriptionCompat.Builder()
        builder.setMediaId(buildMediaId().appendPath(ID_INFO_ITEM).appendPath(ID_STREAM)
            .appendPath(item.serviceId.toString())
            .appendQueryParameter(ID_URL, MusicMode.canonicalUrl(item.url)).build().toString())
            .setTitle(item.name)
            .setSubtitle(item.uploaderName)
            .setDescription(Localization.shortStreamCount(context, item).takeIf { it.isNotEmpty() })
            .setIconUri(item.thumbnailUrl?.let(Uri::parse))

        return MediaBrowserCompat.MediaItem(
            builder.build(),
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        )
    }

    private fun buildMediaId(): Uri.Builder {
        return Uri.Builder().authority(ID_AUTHORITY)
    }

    private fun buildPlaylistMediaId(playlistType: String?): Uri.Builder {
        return buildMediaId()
            .appendPath(ID_BOOKMARKS)
            .appendPath(playlistType)
    }

    private fun buildLocalPlaylistItemMediaId(isRemote: Boolean, playlistId: Long): Uri.Builder {
        return buildPlaylistMediaId(if (isRemote) ID_REMOTE else ID_LOCAL)
            .appendPath(playlistId.toString())
    }

    private fun createLocalPlaylistStreamMediaItem(
        playlistId: Long,
        item: PlaylistStreamEntry,
        index: Int,
    ): MediaBrowserCompat.MediaItem {
        val builder = MediaDescriptionCompat.Builder()
        builder.setMediaId(createMediaIdForPlaylistIndex(false, playlistId, index, item.streamEntity.url))
            .setTitle(item.streamEntity.title)
            .setSubtitle(item.streamEntity.uploader)
            .setIconUri(item.streamEntity.thumbnailUrl?.let(Uri::parse))

        return MediaBrowserCompat.MediaItem(
            builder.build(),
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        )
    }

    private fun createRemotePlaylistStreamMediaItem(
        playlistId: Long,
        item: StreamInfoItem,
        index: Int,
    ): MediaBrowserCompat.MediaItem {
        val builder = MediaDescriptionCompat.Builder()
        builder.setMediaId(createMediaIdForPlaylistIndex(true, playlistId, index, item.url))
            .setTitle(item.name)
            .setSubtitle(item.uploaderName)
            .setIconUri(item.thumbnailUrl?.let(Uri::parse))


        return MediaBrowserCompat.MediaItem(
            builder.build(),
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        )
    }

    private fun createMediaIdForPlaylistIndex(
        isRemote: Boolean,
        playlistId: Long,
        index: Int,
        url: String,
    ): String {
        return buildLocalPlaylistItemMediaId(isRemote, playlistId)
            .appendPath(index.toString())
            .appendQueryParameter(ID_URL, url)
            .build().toString()
    }

    private fun populateHistory(): Single<List<MediaBrowserCompat.MediaItem>> {
        val history = database.streamHistoryDAO().getHistory().firstOrError()
        return history.map { items ->
            items.distinctBy { it.streamId }.map(::createHistoryMediaItem)
        }
    }

    private fun createHistoryMediaItem(streamHistoryEntry: StreamHistoryEntry): MediaBrowserCompat.MediaItem {
        val builder = MediaDescriptionCompat.Builder()
        val mediaId = buildMediaId()
            .appendPath(ID_HISTORY)
            .appendPath(streamHistoryEntry.streamId.toString())
            .build().toString()
        builder.setMediaId(mediaId)
            .setTitle(streamHistoryEntry.streamEntity.title)
            .setSubtitle(streamHistoryEntry.streamEntity.uploader)
            .setIconUri(streamHistoryEntry.streamEntity.thumbnailUrl?.let(Uri::parse))

        return MediaBrowserCompat.MediaItem(
            builder.build(),
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        )
    }

    private fun populateBookmarks(): Single<List<MediaBrowserCompat.MediaItem>> {
        return playlists.firstOrError().map { lists ->
            val pins = lists.pinned.toSet()
            lists.pinned.map { createPlaylistMediaItem(it, true) } +
                lists.all.filterNot { it in pins }.map { createPlaylistMediaItem(it, false) }
        }
    }

    private fun populateLocalPlaylist(playlistId: Long): Single<List<MediaBrowserCompat.MediaItem>> {
        val playlist = LocalPlaylistManager(database).getPlaylistStreams(playlistId).firstOrError()
        return playlist.map { items ->
            items.mapIndexed { index, item ->
                createLocalPlaylistStreamMediaItem(playlistId, item, index)
            }
        }
    }

    private fun populateRemotePlaylist(playlistId: Long): Single<List<MediaBrowserCompat.MediaItem>> {
        return RemotePlaylistManager(database).getPlaylist(playlistId)
            .flatMap { ExtractorHelper.getPlaylistInfo(it.serviceId, it.url, false) }
            .map {
                // ignore it.errors, i.e. ignore errors about specific items, since there would
                // be no way to show the error properly in Android Auto anyway
                it.relatedItems.mapIndexed { index, item ->
                    createRemotePlaylistStreamMediaItem(playlistId, item, index)
                }
            }
    }
    //endregion

    //region Search
    internal fun search(
        query: String,
        searchSongs: (String) -> Single<List<StreamInfoItem>> = MusicRecommendations::searchSongs,
    ): Single<List<MediaBrowserCompat.MediaItem>> =
        searchSongs(query.trim()).map { it.map(::createSongMediaItem) }

    fun onSearch(
        query: String,
        result: Result<List<MediaBrowserCompat.MediaItem>>
    ) {
        if (DEBUG) {
            Log.d(TAG, "onSearch($query)")
        }

        sendResult(result, search(query))
    }

    private fun sendResult(
        result: Result<List<MediaBrowserCompat.MediaItem>>,
        request: Single<List<MediaBrowserCompat.MediaItem>>,
    ) {
        result.detach()
        // The container overload releases completed requests during long car sessions.
        request.subscribe(
            { result.sendResult(it) },
            { error ->
                result.sendResult(null)
                Log.e(TAG, "Cannot load Android Auto media items", error)
            },
            disposables,
        )
    }

    //endregion

    companion object {
        private val TAG: String = MediaBrowserImpl::class.java.getSimpleName()
    }
}
