package org.schabi.newpipe.extractor.services.youtube

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.reactivex.rxjava3.core.Single
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.CancellableCall
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.util.ExtractorHelper
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Exercise real YouTube metadata extraction with a repeatable DNS failure. */
@RunWith(AndroidJUnit4::class)
class StreamInfoDnsHandoffTest {
    private val youtube = ServiceList.YouTube
    private val previousDownloader = NewPipe.getDownloader()
    private val previousClient = NewPipe.getYoutubePlayerClient()
    private val previousDecoder = YoutubeApiDecoder.getLocalDecoder()
    private val previousPoTokenResolver = NewPipe.getYoutubePoTokenResolver()
    private val previousSponsorBlock = youtube.sponsorBlockApiSettings

    @Before
    fun pinExtractorSettings() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("dnsHandoffProbe") == "true")
        NewPipe.setYoutubePlayerClient("mweb")
        NewPipe.setYoutubePoTokenResolver(null)
        YoutubeApiDecoder.setLocalDecoder(null)
        youtube.setSponsorBlockApiSettings(null)
    }

    @After
    fun restoreExtractorSettings() {
        NewPipe.init(previousDownloader, NewPipe.getPreferredLocalization(),
            NewPipe.getPreferredContentCountry())
        NewPipe.setYoutubePlayerClient(previousClient)
        NewPipe.setYoutubePoTokenResolver(previousPoTokenResolver)
        YoutubeApiDecoder.setLocalDecoder(previousDecoder)
        youtube.setSponsorBlockApiSettings(previousSponsorBlock)
    }

    @Test
    fun loadsStreamInfoWithWorkingDns() {
        assertStreamLoads("dnsControl0", failedLookups = 0)
    }

    @Test
    fun retriesWhenDnsReturnsAfterFirstFailure() {
        assertStreamLoads("dnsHandoff0", failedLookups = 1)
    }

    @Test
    fun retriesWhenDnsReturnsAfterSecondFailure() {
        assertStreamLoads("dnsHandoff1", failedLookups = 2)
    }

    @Test
    fun reportsPersistentDnsFailureAfterTwoRetries() {
        val videoId = "dnsOffline0"
        val fixture = installFixture(videoId, failedLookups = 3)
        loadStream(videoId).test().awaitDone(15, TimeUnit.SECONDS)
            .assertError { it is ExtractionException && it.cause is UnknownHostException }
            .assertNoValues()
        assertEquals(3, fixture.nextRequests.get())
    }

    @Test
    fun doesNotRetryUnrelatedExtractionFailure() {
        val videoId = "dnsOther000"
        val failure = IOException("Unrelated fixture failure")
        val fixture = installFixture(videoId, failedLookups = 1, failure = failure)
        loadStream(videoId).test().awaitDone(5, TimeUnit.SECONDS)
            .assertError { it is ExtractionException && it.cause === failure }
            .assertNoValues()
        assertEquals(1, fixture.nextRequests.get())
    }

    @Test
    fun disposingTheLoadCancelsPendingRetry() {
        val videoId = "dnsCancel00"
        val fixture = installFixture(videoId, failedLookups = 1)
        val result = loadStream(videoId).test()
        result.dispose()
        result.await(1500, TimeUnit.MILLISECONDS)
        result.assertNoValues().assertNoErrors().assertNotComplete()
        assertEquals(1, fixture.nextRequests.get())
    }

    private fun assertStreamLoads(videoId: String, failedLookups: Int) {
        val fixture = installFixture(videoId, failedLookups)
        val result = loadStream(videoId).test().awaitDone(15, TimeUnit.SECONDS)
        result.assertValue {
            it.id == videoId && it.name == "DNS fixture" && it.videoStreams.isNotEmpty()
        }.assertComplete()
        assertEquals(failedLookups + 1, fixture.nextRequests.get())
    }

    private fun loadStream(videoId: String): Single<StreamInfo> =
        ExtractorHelper.getStreamInfo(youtube.serviceId, "https://www.youtube.com/watch?v=$videoId", false)

    private fun installFixture(
        videoId: String,
        failedLookups: Int,
        failure: IOException = UnknownHostException("Unable to resolve host www.youtube.com"),
    ): YoutubeMetadataFixture {
        val fixture = YoutubeMetadataFixture(videoId, failedLookups, failure)
        NewPipe.init(fixture, NewPipe.getPreferredLocalization(), NewPipe.getPreferredContentCountry())
        return fixture
    }

    private class YoutubeMetadataFixture(
        private val videoId: String,
        private val failedLookups: Int,
        private val failure: IOException,
    ) : Downloader() {
        val nextRequests = AtomicInteger()
        private val client = OkHttpClient()
        private val next = """{"responseContext":{"serviceTrackingParams":[]},"contents":{}}"""
        private val player = """{
            "playabilityStatus":{"status":"OK"},
            "videoDetails":{"videoId":"$videoId","title":"DNS fixture","lengthSeconds":"30"},
            "microformat":{"playerMicroformatRenderer":{"uploadDate":"2026-11-01"}},
            "streamingData":{"adaptiveFormats":[{"itag":18,"url":"https://example.invalid/video.mp4?source=test",
                "mimeType":"video/mp4","bitrate":200000,"contentLength":"2048",
                "approxDurationMs":"30000","width":640,"height":360,"fps":30}]}
        }"""

        override fun execute(request: Request): Response {
            val url = request.url()
            return when {
                url.endsWith("/sw.js_data") -> response(url, "\"2.20261128.00.00\"")
                url.endsWith("/decoder/latest-player") ->
                    response(url, """{"player":"dns-fixture","signatureTimestamp":12345}""")
                else -> throw IOException("Unexpected synchronous fixture request: $url")
            }
        }

        override fun executeAsync(request: Request, callback: AsyncCallback): CancellableCall {
            val url = request.url()
            val call = CancellableCall(client.newCall(okhttp3.Request.Builder().url(url).build()))
            try {
                when {
                    url.contains("/youtubei/v1/next?") -> {
                        if (nextRequests.incrementAndGet() <= failedLookups) {
                            callback.onError(failure)
                        } else {
                            callback.onSuccess(response(url, next))
                        }
                    }
                    url.contains("/youtubei/v1/player?") -> callback.onSuccess(response(url, player))
                    url.startsWith("https://returnyoutubedislikeapi.com/") ->
                        callback.onSuccess(response(url,
                            """{"id":"$videoId","likes":0,"dislikes":0,"viewCount":0}"""))
                    else -> throw IOException("Unexpected asynchronous fixture request: $url")
                }
            } finally {
                call.setFinished()
            }
            return call
        }

        private fun response(url: String, body: String) = Response(
            200, "OK", mapOf("Content-Type" to listOf("application/json")),
            body, body.toByteArray(), url,
        )
    }
}
