package org.schabi.newpipe.player.music

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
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
    val playablePins = pinned.filter(::canPlay)

    companion object {
        const val PINS_KEY = "leadpipe_music_playlist_pins"

        internal fun canPlay(item: PlaylistLocalItem) = when (item) {
            is PlaylistMetadataEntry -> item.streamCount > 0
            // Remote counts can be unknown or infinite.
            is PlaylistRemoteEntity -> item.streamCount != 0L
            else -> false
        }

        internal fun key(item: PlaylistLocalItem): String = when (item) {
            is PlaylistMetadataEntry -> "local:${item.uid}"
            is PlaylistRemoteEntity -> "remote:${item.uid}"
            else -> error("Unknown playlist type")
        }

        internal fun read(context: Context): Set<String> =
            PreferenceManager.getDefaultSharedPreferences(context).getStringSet(PINS_KEY, null).orEmpty()

        internal fun save(context: Context, items: List<PlaylistLocalItem>) {
            savePins(context, items.mapTo(mutableSetOf(), ::key))
        }

        /** A filtered list may omit other pinned playlists. Only change this row's key. */
        fun toggle(context: Context, item: PlaylistLocalItem) {
            val pins = read(context).toMutableSet()
            val id = key(item)
            if (!pins.add(id)) pins.remove(id)
            savePins(context, pins)
        }

        private fun savePins(context: Context, pins: Set<String>) {
            PreferenceManager.getDefaultSharedPreferences(context).edit { putStringSet(PINS_KEY, pins) }
        }

        @JvmStatic
        fun pinLocal(context: Context, id: Long) {
            savePins(context, read(context) + "local:$id")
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
                    if (key == null || key == PINS_KEY) emitter.onNext(read(context))
                }
                preferences.registerOnSharedPreferenceChangeListener(listener)
                emitter.setCancellable { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
                emitter.onNext(read(context))
            }, BackpressureStrategy.LATEST)
            return Flowable.combineLatest(playlists, selections, ::MusicPlaylists)
        }
    }
}
