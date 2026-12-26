package org.schabi.newpipe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseChannelTest {
    private val installed = "5.7.1.84"

    private fun item(n: Int, preview: Boolean = false, db: Int? = 909, abi: String = "arm64-v8a"): String {
        val marker = db?.let { "<!-- leadpipe-room: $it -->" }.orEmpty()
        return """{"tag_name":"leadpipe/v5.7.1.$n","draft":false,"prerelease":$preview,
            "body":"Notes\n$marker","assets":[{"name":"LeadPipe-5.7.1.$n-123456abc-20261226T010203Z-$abi.apk","state":"uploaded"}]}"""
    }

    private fun parse(vararg items: String) =
        LeadPipeRelease.recent(items.joinToString(",", "[", "]"), arrayOf("arm64-v8a"))

    @Test fun stableExcludesPreviewsAndDraftsWhilePreviewAcceptsNewerStable() {
        val releases = parse(item(84), item(87, true), item(86),
            item(88).replace("\"draft\":false", "\"draft\":true"), item(85, true))
        assertEquals("5.7.1.86", LeadPipeRelease.select(releases, false, installed, 909)?.version)
        assertEquals("5.7.1.87", LeadPipeRelease.select(releases, true, installed, 909)?.version)
        assertEquals("5.7.1.86", LeadPipeRelease.select(parse(item(85, true), item(86)), true, installed, 909)?.version)
        assertNull(LeadPipeRelease.select(parse(item(87, true)), false, installed, 909))
    }

    @Test fun eligibilityRequiresCompatibleDatabaseAndDevice() {
        val releases = parse(item(88, db = 908), item(87, db = null), item(86, abi = "x86"), item(85, db = 910))
        val selected = LeadPipeRelease.select(releases, true, installed, 909)!!
        assertEquals("5.7.1.85", selected.version)
        assertEquals("Notes", selected.notes)
        assertTrue(releases.take(2).none { it.supportsDatabase(909) })
        assertNull(releases[2].downloadUrl)
    }

    @Test fun promotionRequiresNoNewApkAndDoesNotChangeSavedChannel() {
        val preview = parse(item(84, true))
        val promoted = parse(item(84))
        assertEquals(true, LeadPipeChannels.initialChannel(null, preview, installed))
        assertEquals(false, LeadPipeChannels.initialChannel(false, preview, installed))
        assertEquals(false, LeadPipeChannels.initialChannel(null, promoted, installed))
        assertEquals(true, LeadPipeChannels.initialChannel(true, promoted, installed))
        assertNull(LeadPipeChannels.initialChannel(null, parse(item(85, true)), installed))
        assertEquals(0, promoted.single().compareToInstalled(installed))
        assertEquals(-1, parse(item(82)).single().compareToInstalled(installed))
    }
}
