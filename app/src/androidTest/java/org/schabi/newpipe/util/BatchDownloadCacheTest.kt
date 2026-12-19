package org.schabi.newpipe.util

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.InfoItem.InfoType.STREAM
import org.schabi.newpipe.extractor.stream.StreamInfo

@RunWith(AndroidJUnit4::class)
class BatchDownloadCacheTest {
    @Test
    fun failedBatchItemDoesNotPoisonRetryOrReplaceCachedMetadata() {
        val cache = InfoCache.getInstance()
        val request = "https://example.org/request"
        val canonical = "https://example.org/canonical"
        val success = StreamInfo(0, "id", canonical, "title")
        try {
            ExtractorHelper.cacheInfo(0, request, StreamInfo(), STREAM)
            assertNull(cache.getFromKey(0, request, STREAM))

            ExtractorHelper.cacheInfo(0, request, success, STREAM)
            ExtractorHelper.cacheInfo(0, request, StreamInfo(), STREAM)
            assertSame(success, cache.getFromKey(0, request, STREAM))
            assertSame(success, cache.getFromKey(0, canonical, STREAM))
        } finally {
            cache.removeInfo(0, request, STREAM)
            cache.removeInfo(0, canonical, STREAM)
        }
    }
}
