package org.schabi.newpipe.fragments.list.channel

import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.ArtistControlsBinding
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.player.music.ArtistAlbums
import org.schabi.newpipe.util.NavigationHelper

internal class ArtistControls(private val views: ArtistControlsBinding, info: ChannelInfo) {
    private val context = views.root.context
    private val albums = ArtistAlbums(info)
    private var dialog: AlertDialog? = null
    private var loading: Disposable? = null

    init {
        views.root.isVisible = albums.canPlay
        views.artistPlay.setOnClickListener { chooseOrder(enqueue = false) }
        views.artistEnqueue.setOnClickListener { chooseOrder(enqueue = true) }
        views.artistCancel.setOnClickListener { cancel() }
    }

    private fun chooseOrder(enqueue: Boolean) {
        if (loading?.isDisposed == false || dialog?.isShowing == true) return
        if (!albums.canShuffleAlbums) {
            load(enqueue, false)
            return
        }
        val choices = arrayOf(
            context.getString(R.string.artist_album_order),
            context.getString(R.string.artist_shuffle_albums),
        )
        dialog = AlertDialog.Builder(context)
            .setTitle(if (enqueue) R.string.artist_enqueue_albums else R.string.artist_play_albums)
            .setItems(choices) { _, index -> load(enqueue, index == 1) }
            .setNegativeButton(R.string.cancel, null)
            .setOnDismissListener { dialog = null }
            .show()
    }

    private fun load(enqueue: Boolean, shuffleAlbums: Boolean) {
        setLoading(true)
        loading = albums.load(shuffleAlbums)
            .observeOn(AndroidSchedulers.mainThread())
            .doOnSuccess { result ->
                val queue = result.queue ?: return@doOnSuccess
                if (enqueue) {
                    NavigationHelper.quickEnqueuePlaylistOnPlayer(context, queue, false)
                } else {
                    NavigationHelper.playOnBackgroundPlayer(context, queue, false)
                }
            }
            .doFinally { setLoading(false) }
            .subscribe({ result ->
                val count = result.skippedAlbums
                if (result.queue == null) {
                    showError()
                } else if (count > 0) {
                    val message = context.resources.getQuantityString(
                        R.plurals.artist_skipped_albums, count, count,
                    )
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }, { error ->
                Log.w("ArtistControls", "Artist queue failed", error)
                showError()
            })
    }

    private fun showError() {
        Toast.makeText(context, R.string.artist_load_failed, Toast.LENGTH_SHORT).show()
    }

    private fun setLoading(active: Boolean) {
        views.artistPlay.isVisible = !active
        views.artistEnqueue.isVisible = !active
        views.artistLoadingPanel.isVisible = active
    }

    fun cancel() {
        dialog?.dismiss()
        loading?.dispose()
    }
}
