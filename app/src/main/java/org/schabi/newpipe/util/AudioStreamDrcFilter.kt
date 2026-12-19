package org.schabi.newpipe.util

import android.content.Context
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.stream.AudioStream

/** YouTube stable volume selects a separate, server-processed audio variant. */
object AudioStreamDrcFilter {
    fun enabled(context: Context, musicQueue: Boolean): Boolean {
        val key = if (musicQueue) R.string.youtube_drc_music_key else R.string.youtube_drc_video_key
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(key), false)
    }

    /** Prefer one variant per track, retaining single-variant tracks and the original order. */
    @JvmStatic
    fun filter(streams: List<AudioStream>, enabled: Boolean): List<AudioStream> {
        if (streams.none { it.isDrc }) return streams
        val preferred = streams.filter { it.isDrc == enabled }.map { track(it) }.toSet()
        return streams.filter { it.isDrc == enabled || track(it) !in preferred }
    }

    /** Keep the selected language and container even if a different track has a closer bitrate. */
    @JvmStatic
    fun downloadVariant(
        streams: List<AudioStream>,
        selected: AudioStream,
        stableVolume: Boolean,
    ): AudioStream {
        if (selected.isDrc == stableVolume) return selected
        return streams.asSequence().filter {
            it.isDrc == stableVolume && it.format == selected.format &&
                it.deliveryMethod == selected.deliveryMethod && track(it) == track(selected)
        }.minByOrNull { kotlin.math.abs(it.averageBitrate - selected.averageBitrate) } ?: selected
    }

    private fun track(stream: AudioStream) =
        stream.audioTrackId ?: stream.audioLocale ?: stream.audioTrackName
}
