package org.schabi.newpipe.local.feed

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.local.feed.FeedRefreshUiPolicy.FailureAction
import org.schabi.newpipe.local.feed.FeedRefreshUiPolicy.failureAction
import org.schabi.newpipe.local.feed.service.FeedLoadService.RequestException
import java.net.UnknownHostException

class FeedDnsErrorTest {
    private val youtube = RequestException(1, "youtube", UnknownHostException("www.youtube.com"))
    private val soundCloud = RequestException(
        2, "soundcloud", ParsingException("Channel lookup", UnknownHostException("api-widget.soundcloud.com"))
    )
    private val serverError = ParsingException("INTERNAL\": Internal error encountered.")
    private val channel = RequestException(3, "0:https://www.youtube.com/channel/test", serverError)

    @Test
    fun wrappedDnsFailuresAcrossServicesOfferOneRetry() {
        assertEquals(FailureAction.RETRY_CONNECTION, failureAction(listOf(youtube, soundCloud), false))
    }

    @Test
    fun youtubeServerErrorsOfferRetryWithoutBlamingTheConnection() {
        assertEquals(FailureAction.RETRY_SERVICE, failureAction(listOf(channel), false))
        assertEquals(FailureAction.RETRY_SERVICE, failureAction(listOf(youtube, channel), false))
    }

    @Test
    fun transientFailuresDoNotCoverFullscreenPlayback() {
        assertEquals(FailureAction.NONE, failureAction(listOf(channel), true))
        assertEquals(FailureAction.NONE, failureAction(listOf(soundCloud), true))
    }

    @Test
    fun unrelatedFailuresRemainReportableEvenWhenTransientRequestsAlsoFailed() {
        val parsing = RequestException(4, "0:channel", ParsingException("Missing channel"))
        assertEquals(FailureAction.REPORT, failureAction(listOf(youtube, parsing), false))
        assertEquals(FailureAction.REPORT, failureAction(listOf(channel, parsing), true))
        assertEquals(FailureAction.REPORT, failureAction(listOf(parsing), false))
        val otherService = RequestException(5, "1:channel", serverError)
        assertEquals(FailureAction.REPORT, failureAction(listOf(otherService), false))
        val warning = RequestException(6, "0:channel", serverError, isWarning = true)
        assertEquals(FailureAction.REPORT, failureAction(listOf(warning), false))
    }

    @Test
    fun successfulRefreshDoesNotOfferRetry() {
        assertEquals(FailureAction.NONE, failureAction(emptyList(), false))
    }
}
