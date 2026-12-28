package org.schabi.newpipe.util

import com.grack.nanojson.JsonParser
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.subjects.SingleSubject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeAiDisclosure
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeLockupStreamInfoItemExtractor
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamInfoItemExtractor
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItemsCollector
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.player.playqueue.QueueRecommendations
import java.io.IOException

class AiDisclosuresTest {
    private fun json(body: String) = JsonParser.`object`().from(body)
    private fun section(header: String, help: String = "") = """
        {"howThisWasMadeSectionViewModel":{"bodyHeader":{"content":"$header"},"bodyText":{
            "commandRuns":[{"onTap":{"innertubeCommand":{"urlEndpoint":{
                "url":"//support.google.com/youtube/answer/$help?hl=fr"
            }}}}]}}}
    """

    private fun watch(vararg items: String) = YoutubeAiDisclosure.fromWatchNext(json("""
        {"engagementPanels":[{},{"engagementPanelSectionListRenderer":{"content":{
          "structuredDescriptionContentRenderer":{"items":[${items.joinToString()}]}
        }}}]}
    """))

    private fun video(id: String) = StreamInfoItem(0, "https://youtu.be/$id", id, StreamType.VIDEO_STREAM)

    @Test fun searchUsesOnlyKnownDisclosuresAcrossPages() {
        val labeled = video("aaaaAAAAaaa").apply { isAiDisclosed = true }
        val unknown = video("bbbbBBBBbbb")
        val other = StreamInfoItem(ServiceList.BiliBili.serviceId, labeled.url, "Other", StreamType.VIDEO_STREAM)
        val page = listOf(labeled, unknown, other)
        assertSame(page, AiDisclosures.searchResults(page, false))
        assertEquals(listOf(unknown, other), AiDisclosures.searchResults(page, true))
        assertTrue(AiDisclosures.searchResults(listOf(video(labeled.name)), true).isEmpty())
        assertEquals(3, page.size)
    }

    @After fun cleanUp() = AiDisclosures.clear()

    @Test fun descriptionSupportsLocalizedHelpLinksAndOlderLabels() {
        assertTrue(watch(section("Made with AI")))
        assertTrue(watch(section("Altered or synthetic content")))
        assertTrue(watch(section("Auto-dubbed", "15569972"), section("Créé avec l’IA", "15447836")))
        assertTrue(watch(section("Modifié", "14328491")))
        assertFalse(watch(section("Auto-dubbed", "15569972"), section("Captured with a camera", "15446725")))
        assertFalse(watch(section("Other", "154478360")))
        assertFalse(watch("""{"expandableVideoDescriptionBodyRenderer":{"descriptionBodyText":{"content":"Made with AI"}}}"""))
        assertFalse(YoutubeAiDisclosure.fromWatchNext(json("{}")))
    }

    @Test fun badgesAreScopedToTheirOwnVideoAndSurviveCollection() {
        val badge = """{"badges":[{"metadataBadgeRenderer":{"label":"AI","icon":{"iconType":"INFO"}}}]}"""
        fun response(primary: String, related: String) = json("""
          {"contents":{"twoColumnWatchNextResults":{
             "results":{"results":{"contents":[{"videoPrimaryInfoRenderer":$primary}]}},
             "secondaryResults":{"secondaryResults":{"results":[{"compactVideoRenderer":$related}]}}
          }}}
        """)
        assertTrue(YoutubeAiDisclosure.fromWatchNext(response(badge,"{}")))
        assertFalse(YoutubeAiDisclosure.fromWatchNext(response("{}",badge)))
        val renderer = json(badge).apply {
            put("videoId","aaaaAAAAaaa")
            put("title",json("""{"simpleText":"Ordinary title"}"""))
        }
        val item = StreamInfoItemsCollector(0).extract(YoutubeStreamInfoItemExtractor(renderer, null))
        assertTrue(item.isAiDisclosed)
        assertFalse(YoutubeAiDisclosure.hasBadge(json("""{"badges":[{"metadataBadgeRenderer":{"label":"Auto-dubbed"}}]}""")))
        val lockup = json("""{"metadata":{"lockupMetadataViewModel":{"metadata":{
            "contentMetadataViewModel":{"metadataRows":[{"metadataParts":[
                {"badge":{"badgeViewModel":{"text":"Made with AI"}}}]}]}}}}}""")
        assertTrue(YoutubeLockupStreamInfoItemExtractor(lockup,null).isAiDisclosed)
    }

    @Test fun automaticSelectionChecksInOrderAndStopsAtFirstAllowedItem() {
        val marked = video("aaaaAAAAaaa").apply { isAiDisclosed = true }
        val hidden = video("bbbbBBBBbbb")
        val clean = video("ccccCCCCccc")
        val items = listOf(marked, hidden, clean, video("ddddDDDDddd"))
        val requests = mutableListOf<String>()
        AiDisclosures.firstAllowed(items) { id ->
            requests.add(id)
            Single.just(id == hidden.name)
        }.test().assertResult(clean)
        assertEquals(listOf(hidden.name, clean.name), requests)
        val alias = StreamInfoItem(0, "https://music.youtube.com/watch?v=bbbbBBBBbbb", "Alias", StreamType.AUDIO_STREAM)
        assertTrue(AiDisclosures.isDisclosed(alias))
        AiDisclosures.firstAllowed(items) { error("unexpected lookup") }.test().assertResult(clean)
        assertSame(marked, QueueRecommendations.nextAutomatic(items.asSequence(), emptyList()))
        val seed = StreamInfo(0,"seed","seed","Seed").apply { relatedItems = items }
        assertEquals(items, QueueRecommendations.upNextBatch(seed))
    }

    @Test fun cachedDisclosuresAndOtherServicesRequireNoLookup() {
        val first = video("aaaaAAAAaaa")
        AiDisclosures.remember(StreamInfo(0,first.name,first.url,"Artist").apply { isAiDisclosed = true })
        val other = StreamInfoItem(ServiceList.BiliBili.serviceId, first.url, "Other", StreamType.VIDEO_STREAM)
        assertFalse(AiDisclosures.isDisclosed(other))
        AiDisclosures.firstAllowed(listOf(first,other)) { error("unexpected lookup") }.test().assertResult(other)
        AiDisclosures.clear()
        assertFalse(AiDisclosures.isDisclosed(first))
    }

    @Test fun checksAreBoundedAndCancelableAndNeverTrustAFailedRequest() {
        val items = List(8) { video("aaaaAAAAaa$it") }
        var count = 0
        AiDisclosures.firstAllowed(items) {
            count++
            if (count == 1) Single.error(IOException()) else Single.just(true)
        }.test().assertResult()
        assertEquals(3,count)
        assertFalse(AiDisclosures.isDisclosed(items.first()))
        val pending = SingleSubject.create<Boolean>()
        val check = AiDisclosures.firstAllowed(items) { pending }.test()
        assertTrue(pending.hasObservers())
        check.dispose()
        assertFalse(pending.hasObservers())
        pending.onSuccess(false)
        check.assertNoValues()
    }
}
