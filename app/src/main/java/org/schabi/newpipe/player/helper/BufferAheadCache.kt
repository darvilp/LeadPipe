package org.schabi.newpipe.player.helper

import android.util.Log
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.upstream.DataSink
import com.google.android.exoplayer2.upstream.DataSpec
import com.google.android.exoplayer2.upstream.cache.Cache
import com.google.android.exoplayer2.upstream.cache.CacheEvictor
import com.google.android.exoplayer2.upstream.cache.CacheSpan
import java.util.TreeSet

/** Prefer evicting inactive sources. If all spans are active the oldest still yields to the cap. */
internal class BufferAheadCacheEvictor(private val capacity: Long) : CacheEvictor {
    private val age = TreeSet(compareBy<CacheSpan> { it.lastTouchTimestamp }.thenComparing { a, b ->
        a.compareTo(b)
    })
    private var size = 0L

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() = Unit

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        if (age.add(span)) size += span.length
        evict(cache, 0)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (age.remove(span)) size -= span.length
    }

    override fun onSpanTouched(cache: Cache, old: CacheSpan, new: CacheSpan) {
        onSpanRemoved(cache, old)
        onSpanAdded(cache, new)
    }

    private fun evict(cache: Cache, incoming: Long) {
        while (age.isNotEmpty() && size + incoming > capacity) {
            val oldest = age.firstOrNull { !BufferAheadSession.protectsKey(it.key) } ?: age.first()
            cache.removeSpan(oldest)
            if (age.contains(oldest)) return
        }
    }
}

/** Limits speculative disk writes without truncating the media delivered to ExoPlayer. */
internal class BufferAheadCacheSink(
    private val sink: DataSink,
    private val source: BufferAheadSession.Source,
) : DataSink {
    private var spec: DataSpec? = null
    private var accepting = false
    private var opened = false
    private var nextBytes = 0L

    override fun open(dataSpec: DataSpec) {
        accepting = true
        opened = false
        nextBytes = 0
        spec = dataSpec.buildUpon()
            .setFlags(dataSpec.flags or DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION).build()
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        val request = spec ?: return
        val resource = request.key ?: return
        if (!accepting) return
        val next = source.isNext
        val count = source.reserveWrite(resource, length)
        if (count > 0) {
            if (!opened) {
                opened = true
                sink.open(request)
            }
            sink.write(buffer, offset, count)
            if (next) nextBytes += count
        }
        if (count < length) {
            // Commit the useful prefix and stop caching this response. Its reader can finish.
            finish()
            accepting = false
        }
    }

    override fun close() {
        finish()
        spec = null
        accepting = false
        if (nextBytes > 0) {
            Log.d("BufferAhead", "Preloaded bytes=$nextBytes total=${source.nextWritten.get()}")
        }
    }

    private fun finish() {
        if (opened) {
            opened = false
            sink.close()
        }
    }
}
