package org.schabi.newpipe.player.helper

import com.google.android.exoplayer2.source.MediaPeriod
import com.google.android.exoplayer2.source.MediaSource
import com.google.android.exoplayer2.source.WrappingMediaSource
import com.google.android.exoplayer2.upstream.Allocator
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** The extra loading applies only to the media periods of the active queue. */
internal class BufferAheadSession(
    heapBytes: Long,
    private val nextLimit: Long = NEXT_BYTES,
) {
    private val memoryLimit = minOf(CURRENT_BYTES, heapBytes / 4)
    private val sources = ConcurrentHashMap<String, Source>()
    @Volatile private var window = Window(null, null)

    // ExoPlayer asks the loading period for its position immediately before asking LoadControl.
    // Both calls are on the playback thread. A negative playback position means a future period.
    private var loading: Source? = null

    init {
        synchronized(sessions) { sessions[this] = Unit }
    }

    fun setWindow(current: String?, next: String?, complete: Boolean = false): Boolean {
        val previous = window
        val updated = Window(current, next?.takeUnless { it == current }, complete)
        window = updated
        previous.current?.takeUnless { it == updated.current }
            ?.let { sources[it]?.nextWritten?.set(0) }
        previous.current?.takeUnless { it == updated.current || it == updated.next }
            ?.let { sources[it]?.keys?.clear() }
        previous.next?.takeUnless { it == updated.current || it == updated.next }
            ?.let { sources[it]?.keys?.clear() }
        return previous != updated
    }

    fun invalidate() {
        setWindow(null, null)
        sources.clear()
    }

    fun source(id: String, finite: Boolean): Source = Source(id, finite).also { sources[id] = it }

    fun shouldLoad(positionUs: Long, aheadUs: Long, allocated: Int, normally: Boolean): Boolean =
        shouldLoad(loading, positionUs, aheadUs, allocated, normally)

    internal fun shouldLoad(
        loadingSource: Source?, positionUs: Long, aheadUs: Long, allocated: Int, normally: Boolean,
    ): Boolean {
        val source = loadingSource?.takeIf { sources[it.id] === it } ?: return normally
        val active = window
        // A later period of the same item (or a repeat) remains part of current playback.
        if (source.id == active.current) {
            if (!source.eligible) return normally
            // Playback keeps the normal start/recovery path, even under a small heap limit.
            if (aheadUs < RECOVERY_US) return normally
            return aheadUs < AHEAD_US && allocated < memoryLimit
        }
        if (positionUs >= 0) return normally
        // ExoPlayer only creates a following period after fully buffering the preceding one.
        if (!canExtendCurrent(active.current)) return normally
        if (source.id == active.next && !source.eligible) return normally
        return active.complete && source.id == active.next && source.eligible &&
            source.nextWritten.get() < nextLimit && allocated < memoryLimit
    }

    fun canExtendCurrent(id: String?): Boolean = id?.let { sources[it]?.eligible } == true
    fun managesFutureLoading(): Boolean = canExtendCurrent(window.current) &&
        loading?.eligible == true

    /** ExoPlayer's total includes the unplayed tail of the current item. */
    fun nextBufferPercent(
        mediaId: String, durationMs: Long, remainingMs: Long, totalBufferedMs: Long,
    ): Int {
        val active = window
        if (!active.complete || mediaId != active.next || !canExtendCurrent(active.current) ||
            sources[mediaId]?.eligible != true || durationMs <= 0 || remainingMs < 0 ||
            totalBufferedMs <= remainingMs
        ) return 0

        val bufferedMs = totalBufferedMs - remainingMs
        return (100.0 * bufferedMs / durationMs).toInt().coerceIn(1, 100)
    }

    internal inner class Source(val id: String, private val finite: Boolean) {
        val keys = ConcurrentHashMap.newKeySet<String>()
        val nextWritten = AtomicLong()
        @Volatile private var cached = false
        @Volatile private var uncached = false
        val eligible get() = finite && cached && !uncached
        val isCurrent get() = sources[id] === this && window.current == id
        val isNext get() = window.let { it.complete && it.next == id } && sources[id] === this

        fun registerCacheable() { cached = true }
        fun registerUncacheable() { uncached = true }
        fun onCacheAccess(key: String) {
            if (eligible && (isCurrent || isNext)) keys.add(key)
        }

        /** Reserve only the bytes that will be written. Reads and playback may still finish. */
        fun reserveWrite(key: String, bytes: Int): Int {
            if (!eligible || isCurrent || !canExtendCurrent(window.current)) {
                onCacheAccess(key)
                return bytes
            }
            if (!isNext) return 0
            while (true) {
                val written = nextWritten.get()
                val count = minOf(bytes.toLong(), nextLimit - written).coerceAtLeast(0).toInt()
                if (count == 0) return 0
                if (nextWritten.compareAndSet(written, written + count)) {
                    keys.add(key)
                    return count
                }
            }
        }

        fun wrap(mediaSource: MediaSource): MediaSource = object : WrappingMediaSource(mediaSource) {
            override fun prepareSourceInternal() {
                sources.putIfAbsent(id, this@Source)
                super.prepareSourceInternal()
            }

            override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator,
                                      startPositionUs: Long): MediaPeriod =
                Period(super.createPeriod(id, allocator, startPositionUs), this@Source)

            override fun releasePeriod(mediaPeriod: MediaPeriod) {
                super.releasePeriod((mediaPeriod as Period).delegate)
            }

            override fun releaseSourceInternal() {
                super.releaseSourceInternal()
                sources.remove(id, this@Source)
            }
        }
    }

    private inner class Period(val delegate: MediaPeriod, val source: Source) : MediaPeriod by delegate {
        override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
            delegate.prepare(object : MediaPeriod.Callback {
                override fun onPrepared(mediaPeriod: MediaPeriod) = callback.onPrepared(this@Period)
                override fun onContinueLoadingRequested(mediaPeriod: MediaPeriod) =
                    callback.onContinueLoadingRequested(this@Period)
            }, positionUs)
        }

        override fun getNextLoadPositionUs(): Long {
            loading = source
            return delegate.nextLoadPositionUs
        }
    }

    private fun protects(key: String): Boolean {
        val active = window
        return active.current?.let { sources[it]?.keys?.contains(key) } == true ||
            active.next?.let { sources[it]?.keys?.contains(key) } == true
    }

    private data class Window(val current: String?, val next: String?, val complete: Boolean = false)

    companion object {
        const val AHEAD_US = 300_000_000L
        const val CURRENT_BYTES = 128 * 1024 * 1024L
        const val NEXT_BYTES = 64 * 1024 * 1024L
        const val DISK_BYTES = 256 * 1024 * 1024L
        private const val RECOVERY_US = 5_000_000L
        private val sessions = WeakHashMap<BufferAheadSession, Unit>()

        fun protectsKey(key: String): Boolean =
            synchronized(sessions) { sessions.keys.any { it.protects(key) } }
    }
}
