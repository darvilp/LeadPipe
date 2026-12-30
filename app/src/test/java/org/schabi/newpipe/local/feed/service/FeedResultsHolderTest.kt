package org.schabi.newpipe.local.feed.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

class FeedResultsHolderTest {
    @Test fun failuresBeforeAndAfterSuccessAreQuiet() {
        val results = FeedResultsHolder(false)
        results.recordFailure(UnknownHostException())
        results.recordSuccess()
        results.recordWarning(IllegalArgumentException())
        results.recordFailure(IllegalStateException())
        assertTrue(results.itemsErrors.isEmpty())
    }

    @Test fun allFailedKeepsDnsCauseAndBoundsLargeRefreshes() {
        val results = FeedResultsHolder(false)
        val error = UnknownHostException()
        repeat(500) { results.recordFailure(error) }
        assertEquals(List(20) { error }, results.itemsErrors)
    }

    @Test fun onlyEnabledWarningsSurvivePartialSuccess() {
        val results = FeedResultsHolder(true)
        results.recordSuccess()
        val warning = IllegalArgumentException()
        results.recordWarning(warning)
        results.recordFailure(UnknownHostException())
        assertEquals(listOf(warning), results.itemsErrors)
    }
}
