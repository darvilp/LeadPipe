package org.schabi.newpipe.fragments.list.search

import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.grack.nanojson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeShortsInfoItemExtractor
import org.schabi.newpipe.extractor.stream.StreamInfoItemsCollector
import org.schabi.newpipe.info_list.InfoItemBuilder
import org.schabi.newpipe.info_list.buildInfoItemState
import org.schabi.newpipe.info_list.holder.StreamInfoItemHolder
import org.schabi.newpipe.util.Localization

@RunWith(AndroidJUnit4::class)
class ShortsSearchResultTest {
    @Test
    fun bothLayoutsShowShortsViewsAndClearThemWhenTheNextCountIsMissing() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val holder = StreamInfoItemHolder(InfoItemBuilder(activity), FrameLayout(activity))
                val collector = StreamInfoItemsCollector(ServiceList.YouTube.serviceId)
                fun checkRow(metadata: String, expected: String) {
                    val card = JsonParser.`object`().from(
                        """
                        {"overlayMetadata":{"primaryText":{"content":"Country Roads cover"},
                          "secondRow":{"metadataParts":[{"text":{"content":"$metadata"}}]}},
                         "onTap":{"innertubeCommand":{"commandMetadata":{
                           "webCommandMetadata":{"url":"/shorts/eXamp1e0001"}}}}}
                        """
                    )
                    val item = collector.extract(YoutubeShortsInfoItemExtractor(card))
                    holder.updateFromItem(item, null)
                    assertEquals(expected, holder.itemAdditionalDetails.text.toString())
                    assertEquals(expected, buildInfoItemState(activity, item, null)?.details.orEmpty())
                }
                checkRow("1.2M views · 2 days ago", Localization.shortViewCount(activity, 1_200_000))
                checkRow("12K ukubukwa", Localization.shortViewCount(activity, 12_000))
                checkRow("2 days ago", "")
            }
        }
    }
}
