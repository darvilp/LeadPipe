package org.schabi.newpipe.local.sponsorblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.ServiceList

class SponsorBlockChannelTest {
    private val youtube = ServiceList.YouTube.serviceId
    private val bili = ServiceList.BiliBili.serviceId
    private val id = "UCVUqQBZtiy34_iN0040XUkA"
    private val url = "https://www.youtube.com/channel/$id"

    @Test
    fun resolvedChannelAndUploaderUseTheSameIdAcrossHostsAndRenames() {
        val channel = SponsorBlockChannel.resolve(youtube, "https://youtube.com/@handle", "Old", id)!!
        val uploader = SponsorBlockChannel.resolve(youtube, "$url/?feature=share", "New")!!
        val music = SponsorBlockChannel.resolve(youtube, "https://music.youtube.com/channel/$id#tab", null)!!
        assertEquals(channel.key, uploader.key)
        assertEquals(channel.key, music.key)
        val original = channel.updatedEntries(emptySet(), true)
        val renamed = uploader.updatedEntries(original, true)
        assertEquals("New\nYouTube:$id", SponsorBlockChannel.label(renamed.single()))
        assertTrue(music.updatedEntries(original, false).isEmpty())
        assertEquals("Old\nYouTube:$id", SponsorBlockChannel.label(original.single()))
    }

    @Test
    fun sameNameDoesNotMergeChannelsOrServices() {
        val first = SponsorBlockChannel.resolve(youtube, url, "Artist")!!
        val second = SponsorBlockChannel.resolve(youtube, url.dropLast(1) + "a", "Artist")!!
        val third = SponsorBlockChannel.resolve(bili, "https://space.bilibili.com/123/?from=home", "Artist")!!
        val entries = listOf(first, second, third).fold(emptySet<String>()) { set, channel ->
            channel.updatedEntries(set, true)
        }
        assertEquals(3, entries.size)
        assertEquals("BiliBili:123", third.key)
        assertEquals(setOf("Artist\n" + second.key, "Artist\n" + third.key),
            first.updatedEntries(entries, false).map(SponsorBlockChannel::label).toSet())
    }

    @Test
    fun missingUnresolvedOrUnsupportedUploadersNeverMatchByName() {
        for (bad in listOf(null, "", "https://youtube.com/@Artist", "https://wrong.com/channel/$id",
            "$url/other", "https://youtube.com/channel/UC", "bad url", "https://space.bilibili.com/123")) {
            assertNull(SponsorBlockChannel.resolve(youtube, bad, "Artist"))
        }
        assertNull(SponsorBlockChannel.resolve(bili, "https://space.bilibili.com/0", "Artist"))
        assertNull(SponsorBlockChannel.resolve(ServiceList.NicoNico.serviceId, url, "Artist", id))
    }
}
