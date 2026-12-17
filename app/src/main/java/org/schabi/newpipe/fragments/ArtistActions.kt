package org.schabi.newpipe.fragments

import android.content.Context
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.preference.PreferenceManager
import androidx.core.content.edit
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.R
import org.schabi.newpipe.database.artist.Artist
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.player.music.ArtistAlbums
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.playqueue.AllMusicPlayQueue
import org.schabi.newpipe.player.playqueue.ArtistCatalogue
import org.schabi.newpipe.player.playqueue.ArtistOrder
import org.schabi.newpipe.player.playqueue.ArtistPages
import org.schabi.newpipe.util.ExtractorHelper
import org.schabi.newpipe.util.NavigationHelper
import java.util.concurrent.TimeUnit

/** Shared order and quantity picker for channel headers, library rows and temporary selections. */
internal class ArtistActions(private val context: Context, private val channel: ChannelInfo? = null) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    private var dialog: AlertDialog? = null
    private var loading: Disposable? = null
    private var closed = false

    fun bind(play: View, enqueue: View, artists: List<Artist>, group: Boolean) {
        play.setOnClickListener { choose(artists, group) }
        enqueue.setOnClickListener { choose(artists, group, next = false) }
        enqueue.setOnLongClickListener {
            choose(artists, group, next = true)
            true
        }
        ViewCompat.replaceAccessibilityAction(enqueue, AccessibilityActionCompat.ACTION_LONG_CLICK,
            context.getString(R.string.enqueue_next_stream)) { v, _ -> v.performLongClick() }
    }

    fun choose(artists: List<Artist>, group: Boolean, next: Boolean? = null) {
        if (artists.isEmpty() || closed) return
        if (!group && channel == null) {
            val artist = artists.single()
            val url = ServiceList.YouTube.channelLHFactory.getUrl("channel/${artist.channel}")
            request(ExtractorHelper.getChannelInfo(artist.service, url, false).timeout(10, TimeUnit.SECONDS)) {
                chooseOrder(artists, false, next, it)
            }
        } else chooseOrder(artists, group, next, channel)
    }

    private fun chooseOrder(artists: List<Artist>, group: Boolean, next: Boolean?, info: ChannelInfo?) {
        val source = info?.let(::ArtistAlbums)
        if (source?.canPlay == false) {
            Toast.makeText(context, R.string.artist_load_failed, Toast.LENGTH_LONG).show()
            return
        }
        val modes = buildMap {
            put(ArtistOrder.PAGE, if (group) R.string.artist_group_order else R.string.artist_page_order)
            put(ArtistOrder.SONGS, R.string.artist_mix_songs)
            if (source?.hasAlbums != false && !group) put(ArtistOrder.ALBUMS, R.string.artist_album_sequence)
            if (source?.canShuffleAlbums != false) put(ArtistOrder.SHUFFLE_ALBUMS, R.string.artist_shuffle_albums)
            if (group) put(ArtistOrder.RADIO, R.string.artist_radio)
        }
        val title = when (next) {
            null -> R.string.artist_play
            false -> R.string.enqueue
            true -> R.string.enqueue_next_stream
        }
        val key = if (group) "artist_group_order" else "artist_play_order"
        val default = if (group) ArtistOrder.RADIO else ArtistOrder.PAGE
        val checked = modes.keys.indexOfFirst { it.name == prefs.getString(key, default.name) }
        pick(title, modes.values, checked) { index ->
            val mode = modes.keys.elementAt(index)
            prefs.edit { putString(key, mode.name) }
            if (next == null) {
                play(artists, mode, info)
            } else {
                val countKey = if (mode.albums) "artist_album_count" else "artist_track_count"
                val counts = if (mode.albums) listOf(1, 3, null) else listOf(10, 25, null)
                val labels = if (mode.albums) listOf(R.string.artist_one_album, R.string.artist_three_albums)
                    else listOf(R.string.artist_10_songs, R.string.artist_25_songs)
                pick(title, labels + R.string.artist_all_tracks, prefs.getInt(countKey, 0)) {
                    prefs.edit { putInt(countKey, it) }
                    load(artists, mode, counts[it], next, info)
                }
            }
        }
    }

    fun play(artists: List<Artist>, mode: ArtistOrder, info: ChannelInfo? = null) {
        MusicMode.chooseQueueAction(context, { load(artists, mode, null, false, info) },
            { load(artists, mode, null, null, info) })
    }

    private fun pick(title: Int, labels: Collection<Int>, checked: Int, chosen: (Int) -> Unit) {
        dialog = AlertDialog.Builder(context).setTitle(title)
            .setSingleChoiceItems(labels.map { context.getString(it) }.toTypedArray(), checked.coerceAtLeast(0)) { d, i ->
                d.dismiss()
                chosen(i)
            }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun load(artists: List<Artist>, order: ArtistOrder, limit: Int?, next: Boolean?, info: ChannelInfo?) {
        val pages = ArtistPages(ArtistCatalogue(info)::read)
        request(pages.start(artists.map { it.channel }, order, limit)) { batch ->
            val queue = AllMusicPlayQueue.start(batch, false)
            if (queue == null) {
                Toast.makeText(context, R.string.artist_load_failed, Toast.LENGTH_LONG).show()
            } else {
                if (next == null) NavigationHelper.playOnBackgroundPlayer(context, queue, false)
                else NavigationHelper.quickEnqueuePlaylistOnPlayer(context, queue, next)
                if (batch.progress.skipped > 0) Toast.makeText(context, R.string.artist_skips, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun <T : Any> request(source: Single<T>, ready: (T) -> Unit) {
        if (closed) return
        loading?.dispose()
        val progress = AlertDialog.Builder(context).setMessage(R.string.artist_loading)
            .setNegativeButton(R.string.cancel) { _, _ -> loading?.dispose() }
            .setOnCancelListener { loading?.dispose() }.show()
        dialog = progress
        loading = source.subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread())
            .doFinally { progress.dismiss() }
            .subscribe(ready, {
                Log.w("ArtistActions", "Cannot load artist selection", it)
                Toast.makeText(context, R.string.artist_load_failed, Toast.LENGTH_LONG).show()
            })
    }

    fun cancel() {
        closed = true
        loading?.dispose()
        dialog?.dismiss()
    }
}
