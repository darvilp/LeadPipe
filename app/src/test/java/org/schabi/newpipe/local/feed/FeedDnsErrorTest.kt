package org.schabi.newpipe.local.feed

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.local.feed.service.FeedLoadService.RequestException
import java.net.UnknownHostException

class FeedDnsErrorTest {
    private val youtube = RequestException(1, "youtube", UnknownHostException("www.youtube.com"))
    private val soundCloud = RequestException(
        2, "soundcloud", ParsingException("Channel lookup", UnknownHostException("api-widget.soundcloud.com"))
    )

    @Test
    fun wrappedDnsFailuresAcrossServicesOfferOneRetry() {
        assertTrue(FeedRefreshUiPolicy.hasOnlyDnsFailures(listOf(youtube, soundCloud)))
    }

    @Test
    fun unrelatedFailuresRemainReportableEvenWhenDnsAlsoFailed() {
        val parsing = RequestException(3, "channel", ParsingException("Missing channel"))
        assertFalse(FeedRefreshUiPolicy.hasOnlyDnsFailures(listOf(youtube, parsing)))
        assertFalse(FeedRefreshUiPolicy.hasOnlyDnsFailures(listOf(parsing)))
    }

    @Test
    fun successfulRefreshDoesNotOfferRetry() {
        assertFalse(FeedRefreshUiPolicy.hasOnlyDnsFailures(emptyList()))
    }
}
