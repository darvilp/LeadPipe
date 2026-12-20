package org.schabi.newpipe.player

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.SerialDisposable
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicRecommendations
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueRecommendations
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.util.AiDisclosures

/**
 * Owns the auto-queue feature: appending the next related stream when the queue is about to run
 * out, the round-play part chain detection and the delayed enqueue timer.
 */
class AutoQueueController(private val player: Player) {

    private val context = player.context
    private val prefs = player.prefs

    private val handler = Handler(Looper.getMainLooper())
    private var enqueueTimer: Runnable? = null
    private val disclosureCheck = SerialDisposable()
    private val filterKey = context.getString(R.string.exclude_ai_auto_queue_key)
    private val filterListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == filterKey && player.currentMetadata?.serviceId == ServiceList.YouTube.serviceId) {
            if (prefs.getBoolean(filterKey, false)) {
                player.playQueue?.removeUnplayedAutomaticTail()
            }
            refreshRecommendation()
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(filterListener)
    }

    fun destroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(filterListener)
        disclosureCheck.dispose()
    }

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
        enqueueTimer?.let { handler.removeCallbacks(it) }
        enqueueTimer = null
    }

    fun maybeAutoQueueNextStream(info: StreamInfo, forceEnqueue: Boolean) {
        val playQueue = player.playQueue ?: return
        val selected = playQueue.item ?: return
        if (playQueue.isDisposed || player.currentMetadata?.uuid != selected.uuid) return
        if (playQueue.hasPendingMusic()) return
        if (playQueue.isMusicMode) {
            if (!forceEnqueue && !playQueue.hasArtistTail()) maybeAutoQueueMusic(playQueue, info)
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
                val nextPart = QueueRecommendations.nextAutomatic(
                    sequenceOf(partitions[p]), playQueue.streams,
                )
                if (nextPart != null) {
                    playQueue.appendAutoQueued(SinglePlayQueue(nextPart).streams)
                    return
                }
            }
        }

        if (!forceEnqueue && (playQueue.index != playQueue.size() - 1
                || player.repeatMode != RepeatMode.OFF
                || !PlayerHelper.isAutoQueueEnabled(context))) {
            return
        }

        val roundPlay = info.serviceId == ServiceList.BiliBili.serviceId && info.isRoundPlayStream
        val skipLongVideos = !roundPlay && prefs.getBoolean(
            context.getString(R.string.dont_auto_queue_long_key), true,
        )
        val candidates = QueueRecommendations.relatedStreams(info).filter {
            !skipLongVideos || it.duration < 360
        }
        appendSuggestion(playQueue, candidates)
    }

    private fun appendSuggestion(queue: PlayQueue, candidates: Sequence<StreamInfoItem>) {
        val music = queue.isMusicMode
        fun append(item: StreamInfoItem) {
            val next = if (music) MusicMode.queueFor(item) else SinglePlayQueue(item)
            queue.appendAutoQueued(next.streams)
        }

        if (!prefs.getBoolean(filterKey, false) ||
            player.currentMetadata?.serviceId != ServiceList.YouTube.serviceId
        ) {
            QueueRecommendations.nextAutomatic(candidates, queue.streams)?.let(::append)
            return
        }

        val seed = queue.item?.uuid ?: return
        val eligible = QueueRecommendations.automaticCandidates(candidates, queue.streams).toList()
        disclosureCheck.set(
            AiDisclosures.firstAllowed(eligible)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ item ->
                    // A manual enqueue, queue switch or track change wins over a late response.
                    if (player.playQueue !== queue || queue.isDisposed || queue.item?.uuid != seed
                        || player.currentMetadata?.uuid != seed || queue.isMusicMode != music
                        || queue.index != queue.size() - 1 || queue.hasPendingMusic()
                        || player.repeatMode != RepeatMode.OFF || !prefs.getBoolean(filterKey, false)
                    ) return@subscribe
                    val enabled = if (music) {
                        canAutoQueueMusic(queue, seed)
                    } else {
                        PlayerHelper.isAutoQueueEnabled(context)
                    }
                    if (enabled) append(item)
                }, { error -> Log.w(Player.TAG, "Unable to check automatic suggestion", error) })
        )
    }

    fun clearMusicSearch() {
        disclosureCheck.set(null)
        musicSearch.set(null)
        musicQueue = null
        musicSeedId = null
        lastArtist = null
        lastSongs = emptyList()
    }

    /** A duplicate-only final page can finish without a new track metadata event. */
    fun onAllMusicQueueEdited() {
        val queue = player.playQueue?.takeIf { it.hasAllMusic() } ?: return
        if (queue.isComplete && queue.isMusicMode && queue.index == queue.size() - 1) {
            player.currentStreamInfo.ifPresent { maybeAutoQueueNextStream(it, false) }
        }
    }

    fun refreshRecommendation() {
        cancelEnqueueTimer()
        clearMusicSearch()
        player.currentStreamInfo.ifPresent { maybeAutoQueueNextStream(it, false) }
    }

    fun onMusicAutoQueuePreferenceChanged() {
        val queue = player.playQueue?.takeIf { it.isMusicMode } ?: return
        if (!MusicMode.autoQueueEnabled(context)) {
            queue.removeUnplayedAutomaticTail()
        }
        refreshRecommendation()
    }

    private fun maybeAutoQueueMusic(queue: PlayQueue, info: StreamInfo) {
        val item = queue.item ?: return
        if (musicQueue === queue && musicSeedId == item.uuid) return
        disclosureCheck.set(null)
        musicSearch.set(null)
        musicQueue = queue
        musicSeedId = item.uuid
        if (!canAutoQueueMusic(queue, item.uuid) || info.serviceId != ServiceList.YouTube.serviceId) return

        val artist = MusicRecommendations.artistName(item.uploader).ifEmpty {
            MusicRecommendations.artistName(info.uploaderName)
        }
        if (artist.isEmpty()) return
        if (lastArtist == artist) {
            appendMusicSuggestion(queue, lastSongs)
            return
        }
        musicSearch.set(
            MusicRecommendations.searchSongs(artist)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ songs ->
                    if (canAutoQueueMusic(queue, item.uuid)) {
                        lastArtist = artist
                        lastSongs = songs
                        appendMusicSuggestion(queue, songs)
                    }
                }, { error -> Log.w(Player.TAG, "Unable to find an automatic music track", error) })
        )
    }

    private fun canAutoQueueMusic(queue: PlayQueue, seedId: String): Boolean =
        player.playQueue === queue && queue.isMusicMode && !queue.hasArtistTail() && !queue.isDisposed && queue.isComplete &&
            queue.index == queue.size() - 1 && queue.item?.uuid == seedId &&
            player.repeatMode == RepeatMode.OFF && MusicMode.autoQueueEnabled(context)

    private fun appendMusicSuggestion(queue: PlayQueue, tracks: List<StreamInfoItem>) {
        appendSuggestion(queue, tracks.asSequence())
    }

    /**
     * Schedules the auto-queue of the next part of a round-play stream when playback is about to
     * end. The scheduling is only done if there is no pending enqueue timer.
     *
     * @param streamInfo the current stream info, which must be a round-play stream
     */
    fun scheduleRoundPlayAutoQueue(streamInfo: StreamInfo) {
        if (enqueueTimer != null) return
        val queue = player.playQueue ?: return
        val seedId = queue.item?.uuid ?: return
        val task = Runnable {
            enqueueTimer = null
            if (player.playQueue === queue && queue.item?.uuid == seedId) {
                maybeAutoQueueNextStream(streamInfo, true)
            }
        }
        enqueueTimer = task
        handler.postDelayed(task, maxOf(player.duration - player.currentPosition - 1000, 0))
    }

    private companion object {
        val PART_REGEX = Regex("^(.*?)[?&]p=(\\d+)")
    }
}
