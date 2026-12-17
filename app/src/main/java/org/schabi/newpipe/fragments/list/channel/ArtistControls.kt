package org.schabi.newpipe.fragments.list.channel

import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.artist.Artist
import org.schabi.newpipe.databinding.ArtistControlsBinding
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.fragments.ArtistActions
import org.schabi.newpipe.player.music.ArtistAlbums

internal class ArtistControls(views: ArtistControlsBinding, info: ChannelInfo) {
    private val context = views.root.context
    private val actions = ArtistActions(context, info)
    private val subscriptions = CompositeDisposable()
    private var confirm: AlertDialog? = null

    init {
        val artist = Artist.fromChannel(info.serviceId, info.id, info.name)
            ?: Artist.fromChannel(info.serviceId, info.url, info.name)
        views.root.isVisible = artist != null
        if (artist != null) {
            val dao = NewPipeDatabase.getInstance(context).artistDao()
            val canPlay = ArtistAlbums(info).canPlay
            views.artistPlay.isVisible = canPlay
            views.artistEnqueue.isVisible = canPlay
            actions.bind(views.artistPlay, views.artistEnqueue, listOf(artist), false)
            subscriptions.add(dao.followed(artist.service, artist.channel)
                .observeOn(AndroidSchedulers.mainThread()).subscribe({ matches ->
                    val saved = matches.firstOrNull()
                    views.artistFollow.isEnabled = true
                    views.artistFollow.setText(if (saved == null) R.string.artist_follow else R.string.artist_following)
                    views.artistFollow.setOnClickListener {
                        if (saved == null) write { dao.follow(listOf(artist)) }
                        else confirm = AlertDialog.Builder(context)
                            .setMessage(context.getString(R.string.artist_unfollow_confirm, saved.name))
                            .setPositiveButton(R.string.artist_unfollow) { _, _ -> write { dao.unfollow(saved) } }
                            .setNegativeButton(R.string.cancel, null).show()
                    }
                }, { error() }))
        }
    }

    private fun write(change: () -> Unit) {
        subscriptions.add(Completable.fromAction(change).subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread()).subscribe({}, { error() }))
    }

    private fun error() = Toast.makeText(context, R.string.artist_library_error, Toast.LENGTH_LONG).show()

    fun cancel() {
        subscriptions.clear()
        confirm?.dismiss()
        actions.cancel()
    }
}
