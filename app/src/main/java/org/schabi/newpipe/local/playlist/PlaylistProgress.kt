package org.schabi.newpipe.local.playlist

import android.content.Context
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.util.StreamTypeUtil

/** Derived from the full display order, never from a search result or a saved row index. */
internal class PlaylistProgress(
    private val rows: List<PlaylistStreamEntry>,
    private val lastViewed: Map<Long, Long>,
    val resumeEnabled: Boolean,
) {
    companion object {
        private fun knownDuration(row: PlaylistStreamEntry) =
            row.streamEntity.duration > 0 && !StreamTypeUtil.isLiveStream(row.streamEntity.streamType)

        @JvmStatic
        fun finished(row: PlaylistStreamEntry) = knownDuration(row) &&
            StreamStateEntity(row.streamId, row.progressMillis).isFinished(row.streamEntity.duration)

        @JvmStatic
        fun status(context: Context, row: PlaylistStreamEntry): String? {
            if (row.progressMillis <= 0 || !knownDuration(row) ||
                !PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(context.getString(R.string.enable_watch_history_key), true)
            ) return null
            return if (finished(row)) context.getString(R.string.playlist_progress_watched)
            else context.getString(R.string.playlist_progress_position,
                Localization.getDurationString(row.progressMillis / 1000),
                Localization.getDurationString(row.streamEntity.duration))
        }

        private fun partial(row: PlaylistStreamEntry) = row.progressMillis > 0 && knownDuration(row) && !finished(row)
    }

    val total = rows.size
    val remaining = rows.indices.filterNot { finished(rows[it]) }
    val watched = total - remaining.size
    val complete = total > 0 && remaining.isEmpty()
    val durationKnown = remaining.all { knownDuration(rows[it]) }
    val secondsLeft = remaining.sumOf { index ->
        val row = rows[index]
        if (!knownDuration(row)) 0L else row.streamEntity.duration -
            if (resumeEnabled) row.progressMillis.coerceAtLeast(0) / 1000 else 0L
    }

    private fun accessed(index: Int) = lastViewed[rows[index].streamId] ?: Long.MIN_VALUE

    // A completed video watched elsewhere shouldn't displace an episode still in progress.
    private val partialIndex = remaining.filter { partial(rows[it]) }.maxByOrNull(::accessed)
    private val lastFinished = if (partialIndex == null && watched > 0) {
        rows.indices.filter { finished(rows[it]) && rows[it].streamId in lastViewed }
            .maxByOrNull(::accessed)
    } else null
    val started = watched > 0 || partialIndex != null
    val next = partialIndex ?: remaining.firstOrNull { it > (lastFinished ?: -1) }
    val target = next?.let { rows[it] }
    val resumeMs = if (resumeEnabled && partialIndex != null) target?.progressMillis?.coerceAtLeast(0) ?: 0 else 0

    // At the end offer the earlier gaps explicitly. A running queue never wraps to them.
    fun queue(continueFromHere: Boolean): SinglePlayQueue? {
        val start = if (continueFromHere) next ?: 0 else 0
        val selected = remaining.filter { it >= start }.map { rows[it] }
        if (selected.isEmpty()) return null
        return SinglePlayQueue(selected.map { it.toStreamInfoItem() }, 0).apply {
            if (resumeEnabled) selected.forEachIndexed { index, row ->
                if (partial(row)) setPlaylistResume(index, row.progressMillis)
            }
        }
    }
}
