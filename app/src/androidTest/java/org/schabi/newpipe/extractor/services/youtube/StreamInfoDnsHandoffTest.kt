package org.schabi.newpipe.extractor.services.youtube

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
        assertStreamLoads("dnsControl0", failFirstLookup = false, expectedRequests = 1)
    }

    @Test
    fun retriesWhenDnsReturnsAfterFirstFailure() {
        assertStreamLoads("dnsHandoff0", failFirstLookup = true, expectedRequests = 2)
    }

    private fun assertStreamLoads(videoId: String, failFirstLookup: Boolean, expectedRequests: Int) {
        val fixture = YoutubeMetadataFixture(videoId, failFirstLookup)
        NewPipe.init(fixture, NewPipe.getPreferredLocalization(), NewPipe.getPreferredContentCountry())

        val result = ExtractorHelper.getStreamInfo(youtube.serviceId,
            "https://www.youtube.com/watch?v=$videoId", true)
            .timeout(25, TimeUnit.SECONDS)
            .test()
            .awaitDone(30, TimeUnit.SECONDS)

        result.assertValue {
            it.id == videoId && it.name == "DNS fixture" && it.videoStreams.isNotEmpty()
        }.assertComplete()
        assertEquals(expectedRequests, fixture.nextRequests.get())
    }

    private class YoutubeMetadataFixture(
        private val videoId: String,
        private val failFirstLookup: Boolean,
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
                        if (nextRequests.incrementAndGet() == 1 && failFirstLookup) {
                            callback.onError(UnknownHostException("Unable to resolve host www.youtube.com"))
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
