package org.schabi.newpipe.player.music

import android.content.Context
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Scheduler
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import org.schabi.newpipe.player.playqueue.AllMusicPages
import org.schabi.newpipe.player.playqueue.AllMusicPlayQueue
import org.schabi.newpipe.player.playqueue.MusicCursor
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.ExtractorHelper
import java.util.concurrent.TimeUnit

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

    // Inserting into another queue copies its entries. Keep this an atomic, ordered batch.
    fun loadForEnqueue(context: Context, db: AppDatabase = NewPipeDatabase.getInstance(context)): Single<Result> =
        MusicPlaylists.observe(context, db).firstOrError().flatMap { lists ->
            val local = LocalPlaylistManager(db)
            combine(lists.playablePins) { pin ->
                when (pin) {
                    is PlaylistMetadataEntry -> local.getPlaylistStreams(pin.uid).firstOrError()
                        .map { entries -> entries.map { it.toStreamInfoItem() } }
                    is PlaylistRemoteEntity -> ExtractorHelper.getPlaylistTracks(pin.serviceId, pin.url)
                    else -> error("Unknown playlist type")
                }
            }
        }.subscribeOn(Schedulers.io())

    internal fun combine(
        pins: List<PlaylistLocalItem>,
        timer: Scheduler = Schedulers.computation(),
        loadTracks: (PlaylistLocalItem) -> Single<List<StreamInfoItem>>,
    ): Single<Result> {
        fun batches(items: List<PlaylistLocalItem>, concurrency: Int) =
            Flowable.fromIterable(items).flatMapSingle({ pin ->
                Single.defer { loadTracks(pin) }
                    .subscribeOn(Schedulers.io())
                    .onErrorReturnItem(emptyList())
                    .map { pin to it }
            }, false, concurrency)

        // A slow or offline service must not block local reads or cost a timeout per pin.
        val (remote, local) = pins.partition { it is PlaylistRemoteEntity }
        return batches(local, 1).mergeWith(batches(remote, 3).take(15, TimeUnit.SECONDS, timer))
            .toMap({ it.first }, { it.second })
            .map { loaded ->
                val songs = pins.flatMap { loaded[it].orEmpty() }
                Result(
                    MusicMode.queueFor(songs, deduplicate = true),
                    pins.count { loaded[it].isNullOrEmpty() },
                )
            }
    }
}
