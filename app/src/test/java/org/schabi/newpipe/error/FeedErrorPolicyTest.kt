package org.schabi.newpipe.error

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.AccessRestrictedException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import java.net.UnknownHostException

class FeedErrorPolicyTest {
    @Test
    fun preservesDnsRetryThroughPluginAndFeedWrappers() {
        val failure = ParsingException("channel", UnknownHostException("example.test"))
        assertEquals(RetryPolicy.AUTOMATIC, ErrorResolver.retryPolicy(RuntimeException(failure)))
        assertEquals(RetryPolicy.MANUAL, ErrorResolver.retryPolicy(ParsingException("layout")))
    }

    @Test
    fun respectsExplicitAccessAndUnavailableResults() {
        val dns = UnknownHostException()
        assertEquals(RetryPolicy.MANUAL, ErrorResolver.retryPolicy(AccessRestrictedException("private", dns)))
        assertEquals(RetryPolicy.NEVER, ErrorResolver.retryPolicy(ContentNotAvailableException("gone", dns)))
    }
}
