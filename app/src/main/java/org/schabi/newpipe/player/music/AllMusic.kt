package org.schabi.newpipe.player.music

import android.content.Context
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.player.playqueue.AllMusicPages
import org.schabi.newpipe.player.playqueue.AllMusicPlayQueue
import org.schabi.newpipe.player.playqueue.MusicCursor
import org.schabi.newpipe.player.playqueue.PlayQueue

/** Resolve the current pins only on playback. An active queue keeps its own snapshot. */
internal object AllMusic {
    data class Result(val queue: PlayQueue?, val skipped: Int)

    fun start(
        context: Context,
        shuffle: Boolean = false,
        db: AppDatabase = NewPipeDatabase.getInstance(context),
    ): Single<Result> = MusicPlaylists.observe(context, db).firstOrError().flatMap { lists ->
        val pins = lists.playablePins.map { pin ->
            when (pin) {
                is PlaylistMetadataEntry -> AllMusicPages.localPin(pin.uid, pin.streamCount, shuffle)
                is PlaylistRemoteEntity -> MusicCursor.Remote(pin.serviceId, pin.url)
                else -> error("Unknown playlist type")
            }
        }
        AllMusicPages { AllMusicPages.loadPage(it, db) }.first(pins, shuffle).map { batch ->
            Result(AllMusicPlayQueue.start(batch, shuffle), batch.progress.skipped)
        }
    }.subscribeOn(Schedulers.io())
}
