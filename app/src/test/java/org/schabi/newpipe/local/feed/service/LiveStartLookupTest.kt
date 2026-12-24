package org.schabi.newpipe.local.feed.service

import com.grack.nanojson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.OffsetDateTime

class LiveStartLookupTest {
    private val now = OffsetDateTime.parse("2026-12-24T09:00:00Z")

    private fun parse(
        timestamp: String = "2026-11-02T17:00:00-05:00",
        id: String = "live",
        active: Boolean = true,
        end: String = ""
    ): OffsetDateTime? {
        val response = JsonParser.`object`().from(
            """{"videoDetails":{"videoId":"$id"},
                "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{
                "startTimestamp":"$timestamp","endTimestamp":"$end","isLiveNow":$active}}}}"""
        )
        return LiveStartLookup.parseStart(response, "live", now)
    }

    @Test
    fun readsTheBroadcastStartWithItsUtcOffset() {
        assertEquals(OffsetDateTime.parse("2026-11-02T22:00:00Z").toInstant(), parse()?.toInstant())
    }

    @Test
    fun ignoresMissingMalformedUnrelatedScheduledOrEndedMetadata() {
        assertNull(LiveStartLookup.parseStart(JsonParser.`object`().from("{}"), "live", now))
        assertNull(parse(timestamp = "unknown"))
        assertNull(parse(id = "other"))
        assertNull(parse(active = false))
        assertNull(parse(timestamp = "2026-12-25T00:00:00Z"))
        assertNull(parse(end = "2026-12-24T08:00:00Z"))
    }
}
