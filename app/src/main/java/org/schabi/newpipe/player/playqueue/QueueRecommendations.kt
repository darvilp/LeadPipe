package org.schabi.newpipe.player.playqueue

import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.music.MusicMode

internal object QueueRecommendations {
    private const val UP_NEXT_BATCH_SIZE = 10
    private const val MAX_ADDITIONAL_SEEDS = 4
    private const val MAX_AUTOMATIC_CANDIDATES = 25

    fun relatedStreams(info: StreamInfo): Sequence<StreamInfoItem> =
        info.relatedItems.orEmpty().asSequence().filterIsInstance<StreamInfoItem>()

    fun upNextBatch(info: StreamInfo): List<StreamInfoItem> =
        relatedStreams(info).filter(::isPlayable).take(UP_NEXT_BATCH_SIZE).toList()

    fun additionalSeeds(items: List<PlayerMediaItem>, currentIndex: Int): List<PlayerMediaItem> {
        val others = items.filterIndexed { index, _ -> index != currentIndex }
        val count = minOf(MAX_ADDITIONAL_SEEDS, others.size)
        if (count < 2) return others
        return List(count) { index ->
            val seedIndex = (index.toLong() * others.lastIndex / (count - 1)).toInt()
            others[seedIndex]
        }
    }

    fun appendUpNext(queue: PlayQueue, batches: List<List<StreamInfoItem>>): Int =
        synchronized(queue) {
            val alreadyQueued = queue.streams.mapTo(HashSet()) { key(it.serviceId, it.url) }
            val depth = batches.maxOfOrNull { it.size } ?: 0
            val additions = (0 until depth).asSequence()
                .flatMap { index -> batches.asSequence().mapNotNull { it.getOrNull(index) } }
                .filter { alreadyQueued.add(key(it.serviceId, it.url)) }
                .take(UP_NEXT_BATCH_SIZE)
                .map {
                    if (queue.isMusicMode && it.serviceId == ServiceList.YouTube.serviceId) {
                        PlayerMediaItem.forStreamInfoItem(it, MusicMode.canonicalUrl(it.url))
                    } else {
                        PlayerMediaItem.forStreamInfoItem(it)
                    }
                }
                .toList()
            queue.appendSuggestionsInOrder(additions)
            additions.size
        }

    fun nextAutomatic(
        candidates: Sequence<StreamInfoItem>,
        queued: List<PlayerMediaItem>,
    ): StreamInfoItem? = automaticCandidates(candidates, queued).firstOrNull()

    fun automaticCandidates(
        candidates: Sequence<StreamInfoItem>,
        queued: List<PlayerMediaItem>,
    ): Sequence<StreamInfoItem> = sequence {
        val seen = queued.mapTo(HashSet()) { key(it.serviceId, it.url) }
        for (item in candidates.filter(::isPlayable).take(MAX_AUTOMATIC_CANDIDATES)) {
            if (seen.add(key(item.serviceId, item.url))) yield(item)
        }
    }

    private fun isPlayable(item: StreamInfoItem): Boolean = when (item.streamType) {
        StreamType.VIDEO_STREAM, StreamType.AUDIO_STREAM, StreamType.LIVE_STREAM,
        StreamType.AUDIO_LIVE_STREAM -> true
        else -> false
    }

    private fun key(serviceId: Int, url: String): Pair<Int, String> {
        val canonicalUrl = if (serviceId == ServiceList.YouTube.serviceId) {
            MusicMode.canonicalUrl(url)
        } else url
        return serviceId to canonicalUrl
    }
}
