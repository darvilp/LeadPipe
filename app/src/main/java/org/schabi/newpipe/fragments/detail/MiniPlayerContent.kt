package org.schabi.newpipe.fragments.detail

import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem

internal data class MiniPlayerContent(
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
) {
    companion object {
        fun from(item: PlayerMediaItem, metadata: StreamInfo?): MiniPlayerContent {
            val resolved = metadata?.takeIf { it.matchesQueueItem(item) }
            return MiniPlayerContent(
                resolved?.name?.takeIf { it.isNotBlank() } ?: item.title,
                resolved?.uploaderName?.takeIf { it.isNotBlank() } ?: item.uploader,
                resolved?.thumbnailUrl?.takeIf { it.isNotBlank() } ?: item.thumbnailUrl,
            )
        }
    }
}

internal fun StreamInfo.matchesQueueItem(item: PlayerMediaItem): Boolean =
    serviceId == item.serviceId && (url == item.url || originalUrl == item.url)
