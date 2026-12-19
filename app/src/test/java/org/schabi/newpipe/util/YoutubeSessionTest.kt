package org.schabi.newpipe.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeSessionTest {
    @Test
    fun onlyAssessSessionExpiryOnTheYoutubeHomePage() {
        assertTrue(isYoutubeSessionHome("https://www.youtube.com/"))
        assertTrue(isYoutubeSessionHome("https://m.youtube.com/?app=m"))
        for (url in listOf(null, "about:blank", "https://consent.youtube.com/",
            "https://accounts.google.com/", "https://www.youtube.com/signin",
            "https://www.youtube.com.example.org/", "http://www.youtube.com/")) {
            assertFalse(url, isYoutubeSessionHome(url))
        }
    }
}
