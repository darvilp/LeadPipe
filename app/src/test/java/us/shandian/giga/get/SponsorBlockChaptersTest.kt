package us.shandian.giga.get

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockApiSettings
import us.shandian.giga.get.SponsorBlockChapters.Chapter

class SponsorBlockChaptersTest {
    @Test
    fun usesConfiguredServerAndHashPrefix() {
        val service = ServiceList.YouTube
        val oldSettings = service.sponsorBlockApiSettings
        try {
            service.sponsorBlockApiSettings = SponsorBlockApiSettings().apply {
                youTubeApiUrl = "https://example.test/custom/api/"
            }
            val id = "dQw4w9WgXcQ"
            val url = SponsorBlockChapters.requestUrl(id)
            assertTrue(url.substringBefore('?').matches(
                Regex("https://example[.]test/custom/api/skipSegments/[0-9a-fA-F]{4}")
            ))
            assertFalse(url.contains(id))
            assertTrue(url.contains("hook"))
        } finally {
            service.sponsorBlockApiSettings = oldSettings
        }
    }

    @Test
    fun clipsOverlapsAndIgnoresOtherVideosAndNonSkipActions() {
        val segments = SponsorBlockChapters.parseSegments(
            """[
                {"videoID":"other","segments":[{"actionType":"skip","category":"intro","segment":[0,2]}]},
                {"videoID":"target","segments":[
                    {"actionType":"skip","category":"hook","segment":[1.5,3]},
                    {"actionType":"skip","category":"sponsor","segment":[2,10]},
                    {"actionType":"mute","category":"sponsor","segment":[0,1.5]}
                ]}
            ]""", "target"
        )
        val chapters = SponsorBlockChapters.buildChapters(segments, 4000)
        assertEquals(listOf(
            Chapter(0, 1500, "Video"),
            Chapter(1500, 2000, "[SponsorBlock] hook"),
            Chapter(2000, 3000, "[SponsorBlock] sponsor, hook"),
            Chapter(3000, 4000, "[SponsorBlock] sponsor")
        ), chapters)
        assertTrue(SponsorBlockChapters.buildChapters(segments, 1000).isEmpty())
    }
}
