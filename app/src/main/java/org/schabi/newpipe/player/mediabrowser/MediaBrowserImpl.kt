package org.schabi.newpipe.player.mediabrowser

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.media.MediaBrowserServiceCompat
import androidx.media.MediaBrowserServiceCompat.Result
import androidx.media.utils.MediaConstants
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.CompositeDisposable
import org.schabi.newpipe.MainActivity.DEBUG
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.history.model.StreamHistoryEntry
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import org.schabi.newpipe.local.playlist.RemotePlaylistManager
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.player.music.MusicRecommendations
import org.schabi.newpipe.util.ExtractorHelper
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
) {
    private val playlists = MusicPlaylists.observe(context, database).replay(1).refCount()
    private val disposables = CompositeDisposable()

    init {
        // this will listen to changes in the bookmarks until this MediaBrowserImpl is dispose()d
        var hadPins = false
        disposables.add(
            playlists.subscribe({
                val hasPins = it.pinned.any(::canPlayPlaylist)
                if (hadPins != hasPins) notifyChildrenChanged.accept(ID_ROOT)
                hadPins = hasPins
                notifyChildrenChanged.accept(ID_MUSIC)
                notifyChildrenChanged.accept(ID_BOOKMARKS)
            }, { Log.e(TAG, "Cannot observe playlists", it) })
        )
        
        // listen to changes in history
        disposables.add(
            database.streamHistoryDAO().getHistory().subscribe {
                notifyChildrenChanged.accept(ID_HISTORY) 
            }
        )
        
        // listen to changes in local playlist contents
        disposables.add(
            database.playlistStreamDAO().getAll().subscribe { playlistStreams ->
                // group by playlist ID and notify each playlist's content has changed
                playlistStreams.groupBy { it.playlistUid }.keys.forEach { playlistId ->
                    val mediaId = buildLocalPlaylistItemMediaId(false, playlistId).build().toString()
                    notifyChildrenChanged.accept(mediaId)
                }
            }
        )
        
        // listen to changes in remote playlist metadata (content changes require re-fetching)
        disposables.add(
            database.playlistRemoteDAO().getAll().subscribe { remotePlaylists ->
                // notify that remote playlist contents might have changed
                remotePlaylists.forEach { playlist ->
                    val mediaId = buildLocalPlaylistItemMediaId(true, playlist.uid).build().toString()
                    notifyChildrenChanged.accept(mediaId)
                }
            }
        )
    }

    //region Cleanup
    fun dispose() {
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
        val root = if (suggested && MusicPlaylists.read(context).isNotEmpty()) ID_MUSIC else ID_ROOT
        return MediaBrowserServiceCompat.BrowserRoot(root, extras)
    }
    //endregion

    //region onLoadChildren
    fun onLoadChildren(parentId: String, result: Result<List<MediaBrowserCompat.MediaItem>>) {
        if (DEBUG) {
            Log.d(TAG, "onLoadChildren($parentId)")
        }

        result.detach() // allows sendResult() to happen later
        disposables.add(
            onLoadChildren(parentId)
                .subscribe(
                    { result.sendResult(it) },
                    { throwable ->
                        // null indicates an error, see the docs of MediaSessionCompat.onSearch()
                        result.sendResult(null)
                        Log.e(TAG, "onLoadChildren error for parentId=$parentId: $throwable")
                    }
                )
        )
    }

    internal fun onLoadChildren(parentId: String): Single<List<MediaBrowserCompat.MediaItem>> {
        try {
            val parentIdUri = Uri.parse(parentId)
            val path = ArrayList(parentIdUri.pathSegments)

            if (path.isEmpty()) {
                return playlists.firstOrError().map { lists ->
                    buildList {
                        if (lists.pinned.any(::canPlayPlaylist)) {
                            add(createRootMediaItem(ID_MUSIC, context.getString(R.string.music_tab),
                                R.drawable.ic_music_note))
                        }
                        add(createRootMediaItem(ID_BOOKMARKS, context.getString(R.string.playlists),
                            R.drawable.ic_bookmark_white))
                        add(createRootMediaItem(ID_HISTORY, context.getString(R.string.action_history),
                            R.drawable.ic_history_white))
                    }
                }
            }

            when (/*val uriType = */path.removeAt(0)) {
                ID_MUSIC -> return playlists.firstOrError().map { lists ->
                    lists.pinned.filter(::canPlayPlaylist).map {
                        createPlaylistMediaItem(it, pinned = true, playAll = true)
                    }
                }
                ID_BOOKMARKS -> {
                    if (path.isEmpty()) {
                        return populateBookmarks()
                    }
                    if (path.size == 2) {
                        val localOrRemote = path[0]
                        val playlistId = path[1].toLong()
                        if (localOrRemote == ID_LOCAL) {
                            return populateLocalPlaylist(playlistId)
                        } else if (localOrRemote == ID_REMOTE) {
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

    private fun createRootMediaItem(
        mediaId: String?,
        folderName: String?,
        @DrawableRes iconResId: Int
    ): MediaBrowserCompat.MediaItem {
        val builder = MediaDescriptionCompat.Builder()
        builder.setMediaId(mediaId)
        builder.setTitle(folderName)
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
            context.getString(R.string.app_name)
        )
        builder.setExtras(extras)
        return MediaBrowserCompat.MediaItem(
            builder.build(),
            MediaBrowserCompat.MediaItem.FLAG_BROWSABLE
        )
    }

    private fun canPlayPlaylist(item: PlaylistLocalItem) = when (item) {
        is PlaylistMetadataEntry -> item.streamCount > 0
        is PlaylistRemoteEntity -> item.streamCount != 0L
        else -> false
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
        builder.setMediaId(createMediaIdForPlaylistIndex(false, playlistId, index))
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
        builder.setMediaId(createMediaIdForPlaylistIndex(true, playlistId, index))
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
    ): String {
        return buildLocalPlaylistItemMediaId(isRemote, playlistId)
            .appendPath(index.toString())
            .build().toString()
    }

    private fun populateHistory(): Single<List<MediaBrowserCompat.MediaItem>> {
        val history = database.streamHistoryDAO().getHistory().firstOrError()
        return history.map { items ->
            items.map { this.createHistoryMediaItem(it) }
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
            .setIconUri(Uri.parse(streamHistoryEntry.streamEntity.thumbnailUrl))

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
        return RemotePlaylistManager(database).getPlaylist(playlistId).firstOrError()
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

        result.detach() // allows sendResult() to happen later
        disposables.add(
            search(query)
                .subscribe(
                    { result.sendResult(it) },
                    { throwable ->
                        // null indicates an error, see the docs of MediaSessionCompat.onSearch()
                        result.sendResult(null)
                        Log.e(TAG, "Search error for query=\"$query\": $throwable")
                    }
                )
        )
    }

    //endregion

    companion object {
        private val TAG: String = MediaBrowserImpl::class.java.getSimpleName()
    }
}
