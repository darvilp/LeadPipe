package org.schabi.newpipe.player

import android.content.Context
import android.text.format.DateUtils
import com.google.android.exoplayer2.Player as PlaybackPlayer

/** Keep media timestamps unchanged. Only the projected wall-clock time depends on speed. */
internal fun estimatedFinishMillis(nowMs: Long, remainingMs: Long, speed: Float): Long? {
    if (remainingMs <= 0 || !speed.isFinite() || speed <= 0) return null
    val delay = (remainingMs / speed.toDouble()).toLong()
    return if (delay > Long.MAX_VALUE - nowMs) null else nowMs + delay
}

internal fun Context.finishTime(player: PlaybackPlayer?, remainingMs: Long): String? {
    if (player?.isPlaying != true || player.repeatMode != PlaybackPlayer.REPEAT_MODE_OFF ||
        player.isCurrentMediaItemLive
    ) return null
    val end = estimatedFinishMillis(System.currentTimeMillis(), remainingMs, player.playbackParameters.speed)
        ?: return null
    val date = if (DateUtils.isToday(end)) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    return DateUtils.formatDateTime(this, end, DateUtils.FORMAT_SHOW_TIME or date)
}
