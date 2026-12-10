package org.schabi.newpipe.local.subscription

import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.local.subscription.item.ChannelItem

class SubscriptionSortOrderTest {
    private val channels = listOf(
        channel("Alpha", 3, 500),
        channel("Bravo", 8, -1),
        channel("Charlie", 2, 900),
        channel("Delta", 9, 500),
    )

    @Test
    fun subscriberCountSortUsesNamesForTiesAndPutsUnknownLast() {
        assertEquals(listOf("Charlie", "Alpha", "Delta", "Bravo"),
            SubscriptionSortOrder.SUBSCRIBERS.sort(channels).map { it.infoItem.name })
    }

    @Test
    fun recentlyAddedSortUsesLocalSubscriptionIds() {
        assertEquals(listOf("Delta", "Bravo", "Alpha", "Charlie"),
            SubscriptionSortOrder.RECENTLY_ADDED.sort(channels).map { it.infoItem.name })
    }

    private fun channel(name: String, id: Long, subscribers: Long): ChannelItem {
        val info = ChannelInfoItem(0, "https://example.com/$name", name)
        info.subscriberCount = subscribers
        return ChannelItem(info, id)
    }
}
