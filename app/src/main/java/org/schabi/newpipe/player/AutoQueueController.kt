package org.schabi.newpipe.player

import android.util.Log
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.SerialDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicRecommendations
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.util.ExtractorHelper
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS

/**
 * Owns the auto-queue feature: appending the next related stream when the queue is about to run
 * out, the round-play part chain detection and the delayed enqueue timer. The scheduled executor
 * and the pending [Future] live here, so [Player] only has to cancel the timer on teardown.
 */
class AutoQueueController(private val player: Player) {

    private val context = player.context
    private val prefs = player.prefs

    private var enqueueTimer: Future<*>? = null
    private val executor: ScheduledExecutorService = Executors.newScheduledThreadPool(2)
    private val musicSearch = SerialDisposable()
    private var musicQueue: PlayQueue? = null
    private var musicSeedId: String? = null
    private var lastArtist: String? = null
    private var lastSongs = emptyList<StreamInfoItem>()

    /** Splits a part url into (everything before the p parameter, part number). */
    private fun parsePart(url: String): Pair<String, Int>? {
        val match = PART_REGEX.find(url) ?: return null
        val page = match.groupValues[2].toIntOrNull() ?: return null
        return match.groupValues[1] to page
    }

    fun cancelEnqueueTimer() {
        enqueueTimer?.cancel(true)
    }

    fun maybeAutoQueueNextStream(info: StreamInfo, forceEnqueue: Boolean) {
        val playQueue = player.playQueue ?: return
        if (playQueue.isMusicMode) {
            if (!forceEnqueue) maybeAutoQueueMusic(playQueue, info)
            return
        }
        if (!forceEnqueue) clearMusicSearch()

        val partitions: List<StreamInfoItem> = info.partitions
        if (partitions.size > 1 && playQueue.index == playQueue.size() - 1) {
            val queueParts = playQueue.streams.map { parsePart(it.url) }.filterNotNull()
            val p = parsePart(info.url)?.second
            if (p != null
                && queueParts.size == playQueue.size()
                && queueParts.zipWithNext().all { (a, b) -> a.first == b.first && a.second + 1 == b.second }
                && partitions.size > p
            ) {
                playQueue.appendAutoQueued(
                    PlayerHelper.getAutoQueuedSinglePlayQueue(partitions[p]).streams
                )
            }
        }

        if (!forceEnqueue && (playQueue.index != playQueue.size() - 1
                || player.repeatMode != RepeatMode.OFF
                || !PlayerHelper.isAutoQueueEnabled(context))) {
            return
        }

        val dontAutoQueueLongVideos = prefs.getBoolean(
            context.getString(R.string.dont_auto_queue_long_key), true
        )

        // auto queue when starting playback on the last item when not repeating
        val autoQueue = PlayerHelper.autoQueueOf(info, playQueue.streams, dontAutoQueueLongVideos)
        autoQueue?.let { playQueue.appendAutoQueued(it.streams) }
    }

    fun clearMusicSearch() {
        musicSearch.set(null)
        musicQueue = null
        musicSeedId = null
        lastArtist = null
        lastSongs = emptyList()
    }

    private fun maybeAutoQueueMusic(queue: PlayQueue, info: StreamInfo) {
        val item = queue.item ?: return
        if (musicQueue === queue && musicSeedId == item.uuid) return
        musicSearch.set(null)
        musicQueue = queue
        musicSeedId = item.uuid
        if (!canAutoQueueMusic(queue, item.uuid) || info.serviceId != ServiceList.YouTube.serviceId) return

        val artist = MusicRecommendations.artistName(item.uploader).ifEmpty {
            MusicRecommendations.artistName(info.uploaderName)
        }
        if (artist.isEmpty()) return
        if (lastArtist == artist) {
            appendMusicSuggestion(queue, artist, lastSongs)
            return
        }
        musicSearch.set(
            Single.defer {
                ExtractorHelper.searchFor(
                    ServiceList.YouTube.serviceId, artist, listOf(MusicMode.filter(MusicMode.SONGS)),
                    emptyList(),
                )
            }
                .subscribeOn(Schedulers.io())
                .timeout(8, SECONDS)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ result ->
                    if (canAutoQueueMusic(queue, item.uuid)) {
                        lastArtist = artist
                        lastSongs = result.relatedItems.filterIsInstance<StreamInfoItem>()
                        appendMusicSuggestion(queue, artist, lastSongs)
                    }
                }, { error -> Log.w(Player.TAG, "Unable to find an automatic music track", error) })
        )
    }

    private fun canAutoQueueMusic(queue: PlayQueue, seedId: String): Boolean =
        player.playQueue === queue && !queue.isDisposed && queue.isComplete &&
            queue.index == queue.size() - 1 && queue.item?.uuid == seedId &&
            player.repeatMode == RepeatMode.OFF && MusicMode.autoQueueEnabled(context)

    private fun appendMusicSuggestion(queue: PlayQueue, artist: String, tracks: List<StreamInfoItem>) {
        MusicRecommendations.nextTrack(artist, tracks, queue.streams.map { it.url })?.let {
            queue.appendAutoQueued(MusicMode.queueFor(it).streams)
        }
    }

    /**
     * Schedules the auto-queue of the next part of a round-play stream when playback is about to
     * end. The scheduling is only done if there is no pending enqueue timer.
     *
     * @param streamInfo the current stream info, which must be a round-play stream
     */
    fun scheduleRoundPlayAutoQueue(streamInfo: StreamInfo) {
        val timer = enqueueTimer
        if (timer == null || timer.isDone || timer.isCancelled) {
            enqueueTimer = executor.schedule(
                { maybeAutoQueueNextStream(streamInfo, true) },
                Math.max(player.duration - player.currentPosition - 1000, 0),
                MILLISECONDS,
            )
        }
    }

    private companion object {
        val PART_REGEX = Regex("^(.*?)[?&]p=(\\d+)")
    }
}
