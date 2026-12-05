package org.schabi.newpipe.info_list

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ShortsUploaderLookupTest {
    @Test
    fun missingShortBylineUsesTheYoutubeAuthorAndCachesIt() {
        val requests = AtomicInteger()
        val lookup = lookup { chain ->
            requests.incrementAndGet()
            assertEquals("https", chain.request().url.scheme)
            assertEquals("www.youtube.com", chain.request().url.host)
            assertEquals("/oembed", chain.request().url.encodedPath)
            assertEquals("https://www.youtube.com/watch?v=eXamp1e0001",
                chain.request().url.queryParameter("url"))
            chain.answer(200, """{"author_name":"Mississippi Hippie"}""")
        }

        lookup.load(short()).test().awaitDone(5, SECONDS).assertResult("Mississippi Hippie")
        lookup.load(short()).test().assertResult("Mississippi Hippie")
        assertEquals(1, requests.get())
    }

    @Test
    fun usesTheSuppliedBylineAndSkipsOtherItems() {
        val requests = AtomicInteger()
        val lookup = lookup { chain ->
            requests.incrementAndGet()
            chain.answer(200, """{"author_name":"Unexpected name"}""")
        }

        lookup.load(short().apply { uploaderName = "Existing byline" }).test().assertResult()
        lookup.load(short().apply { isShortFormContent = false }).test().assertResult()
        lookup.load(short(ServiceList.BiliBili.serviceId)).test().assertResult()
        assertEquals(0, requests.get())
    }

    @Test
    fun anUnavailableEmbedLeavesTheBylineEmpty() {
        val requests = AtomicInteger()
        val lookup = lookup { chain ->
            requests.incrementAndGet()
            chain.answer(401, "Unavailable for embedding")
        }

        lookup.load(short()).test().awaitDone(5, SECONDS).assertResult()
        lookup.load(short()).test().assertResult()
        assertEquals(1, requests.get())
    }

    @Test
    fun aTransientFailureDoesNotPoisonLaterLookups() {
        val requests = AtomicInteger()
        val lookup = lookup { chain ->
            if (requests.incrementAndGet() == 1) chain.answer(503, "Unavailable")
            else chain.answer(200, """{"author_name":"Actual channel"}""")
        }

        lookup.load(short()).test().awaitDone(5, SECONDS).assertResult()
        lookup.load(short()).test().awaitDone(5, SECONDS).assertResult("Actual channel")
    }

    @Test
    fun disposingARecycledRowsLookupCancelsItsRequest() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val canceled = AtomicBoolean(false)
        val lookup = lookup { chain ->
            started.countDown()
            release.await(5, SECONDS)
            canceled.set(chain.call().isCanceled())
            finished.countDown()
            chain.answer(200, """{"author_name":"Old row"}""")
        }

        val result = lookup.load(short()).test()
        try {
            assertTrue(started.await(5, SECONDS))
            result.dispose()
        } finally {
            release.countDown()
        }
        assertTrue(finished.await(5, SECONDS))
        assertTrue(canceled.get())
        result.assertEmpty()
    }

    private fun lookup(interceptor: Interceptor) = ShortsUploaderLookup(
        OkHttpClient.Builder().addInterceptor(interceptor).build(),
    )

    private fun Interceptor.Chain.answer(code: Int, body: String) = Response.Builder()
        .request(request()).protocol(Protocol.HTTP_1_1).code(code).message(code.toString())
        .body(body.toResponseBody()).build()

    private fun short(serviceId: Int = ServiceList.YouTube.serviceId) = StreamInfoItem(
        serviceId, "https://www.youtube.com/shorts/eXamp1e0001", "Search result", StreamType.VIDEO_STREAM,
    ).apply { isShortFormContent = true }
}
