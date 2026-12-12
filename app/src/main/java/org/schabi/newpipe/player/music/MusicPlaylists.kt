package org.schabi.newpipe.player.music

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import io.reactivex.rxjava3.core.BackpressureStrategy
import io.reactivex.rxjava3.core.Flowable
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import org.schabi.newpipe.local.playlist.RemotePlaylistManager

/** Pins follow the saved playlist order and metadata. Local and remote IDs can overlap. */
class MusicPlaylists private constructor(val all: List<PlaylistLocalItem>, pins: Set<String>) {
    val pinned = all.filter { key(it) in pins }

    companion object {
        private const val KEY = "leadpipe_music_playlist_pins"

        internal fun key(item: PlaylistLocalItem): String = when (item) {
            is PlaylistMetadataEntry -> "local:${item.uid}"
            is PlaylistRemoteEntity -> "remote:${item.uid}"
            else -> error("Unknown playlist type")
        }

        internal fun read(context: Context): Set<String> =
            PreferenceManager.getDefaultSharedPreferences(context).getStringSet(KEY, null).orEmpty()

        internal fun save(context: Context, items: List<PlaylistLocalItem>) {
            val selected = items.mapTo(mutableSetOf(), ::key)
            PreferenceManager.getDefaultSharedPreferences(context).edit().putStringSet(KEY, selected).apply()
        }

        @JvmStatic
        fun isLocalPinned(context: Context, id: Long) = "local:$id" in read(context)

        @JvmStatic
        fun isPinned(context: Context, item: PlaylistLocalItem) = key(item) in read(context)

        fun observe(context: Context, db: AppDatabase = NewPipeDatabase.getInstance(context)): Flowable<MusicPlaylists> {
            val playlists = PlaylistLocalItem.getMergedOrderedPlaylists(
                LocalPlaylistManager(db), RemotePlaylistManager(db),
            )
            val preferences = PreferenceManager.getDefaultSharedPreferences(context)
            val selections = Flowable.create<Set<String>>({ emitter ->
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == null || key == KEY) emitter.onNext(read(context))
                }
                preferences.registerOnSharedPreferenceChangeListener(listener)
                emitter.setCancellable { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
                emitter.onNext(read(context))
            }, BackpressureStrategy.LATEST)
            return Flowable.combineLatest(playlists, selections, ::MusicPlaylists)
        }
    }
}
