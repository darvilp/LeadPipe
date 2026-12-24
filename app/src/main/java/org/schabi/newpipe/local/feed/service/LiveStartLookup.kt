package org.schabi.newpipe.local.feed.service

import android.util.Log
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonWriter
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.util.InfoCache
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit

/** Best-effort metadata after a committed refresh, independent of playback and notifications. */
internal object LiveStartLookup {
    private const val MAX_LOOKUPS = 8
    private val retryDelay = TimeUnit.HOURS.toNanos(1)
    private val attempts = object : LinkedHashMap<String, Long>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>) = size > 128
    }

    @Synchronized
    private fun claim(url: String): Boolean {
        val now = System.nanoTime()
        if (attempts[url]?.let { now - it < retryDelay } == true) return false
        attempts[url] = now
        return true
    }

    fun schedule(database: AppDatabase, subscriptions: List<Long>) {
        Schedulers.io().scheduleDirect {
            try {
                if (database.isOpen && resolve(database, subscriptions)) {
                    FeedEventManager.onLiveDatesChanged()
                }
            } catch (e: Exception) {
                // For example, a backup restore can close Room while the lookup is running.
                Log.d("LiveStartLookup", "Keeping first-seen dates", e)
            }
        }
    }

    internal fun resolve(
        database: AppDatabase,
        subscriptions: List<Long>,
        lookup: (String) -> OffsetDateTime? = ::requestStart
    ): Boolean {
        val dao = database.feedDAO()
        val pending = subscriptions.chunked(500).flatMap {
            dao.unresolvedLives(it, ServiceList.YouTube.serviceId)
        }
        var changed = false
        var budget = MAX_LOOKUPS
        for ((url, links) in pending.groupBy { it.url }) {
            if (!database.isOpen) break
            val start = cachedStart(url) ?: run {
                if (budget == 0 || !claim(url)) return@run null
                budget--
                try {
                    lookup(url)
                } catch (_: Exception) {
                    null
                }
            } ?: continue
            for (link in links) {
                if (!database.isOpen) return changed
                val updated = dao.setLiveStart(
                    link.subscriptionId, link.streamId, url, link.firstSeen, start
                )
                if (updated > 0) changed = true
            }
        }
        return changed
    }

    // Opening details or playing this broadcast may already have fetched its start time.
    private fun cachedStart(url: String): OffsetDateTime? {
        val info = InfoCache.getInstance().getFromKey(
            ServiceList.YouTube.serviceId, url, InfoItem.InfoType.STREAM
        ) as? StreamInfo ?: return null
        if (info.streamType != StreamType.LIVE_STREAM) return null
        return info.startAt.takeIf { it in 1L..System.currentTimeMillis() }
            ?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC) }
    }

    private fun requestStart(url: String): OffsetDateTime? {
        val id = ServiceList.YouTube.streamLHFactory.getId(url)
        val locale = NewPipe.getPreferredLocalization()
        val body = YoutubeParsingHelper.prepareDesktopJsonBuilder(
            locale, NewPipe.getPreferredContentCountry()
        ).value("videoId", id).done()
        val response = YoutubeParsingHelper.getJsonPostResponse(
            "player",
            listOf("\$fields=microformat/playerMicroformatRenderer/liveBroadcastDetails," +
                "videoDetails(videoId,isLive)"),
            JsonWriter.string(body).toByteArray(), locale
        )
        return parseStart(response, id, OffsetDateTime.now())
    }

    internal fun parseStart(response: JsonObject, id: String, now: OffsetDateTime): OffsetDateTime? {
        val video = response.getObject("videoDetails")
        if (video.getString("videoId") != id) return null
        val live = response.getObject("microformat").getObject("playerMicroformatRenderer")
            .getObject("liveBroadcastDetails")
        if (!live.getBoolean("isLiveNow") && !video.getBoolean("isLive")) return null
        if (!live.getString("endTimestamp").isNullOrBlank()) return null
        val timestamp = live.getString("startTimestamp") ?: return null
        return try {
            OffsetDateTime.parse(timestamp).takeIf {
                it.toInstant().isAfter(Instant.EPOCH) && !it.isAfter(now)
            }
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
