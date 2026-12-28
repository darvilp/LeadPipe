package org.schabi.newpipe.util

import io.reactivex.rxjava3.core.Maybe
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.services.youtube.YoutubeAiDisclosure
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.utils.JsonUtils
import java.util.concurrent.TimeUnit

/** Search/list binding is local only. Only automatic queue selection can request missing metadata. */
object AiDisclosures {
    private const val MAX_LOOKUPS = 3
    private val lifetime = TimeUnit.MINUTES.toNanos(30)
    private data class Result(val disclosed: Boolean, val savedAt: Long = System.nanoTime())

    private val recent = object : LinkedHashMap<String, Result>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Result>) = size > 128
    }

    @JvmStatic
    @Synchronized
    fun clear() = recent.clear()

    @JvmStatic
    fun remember(info: StreamInfo) {
        if (info.serviceId == ServiceList.YouTube.serviceId) {
            remember(info.id, info.isAiDisclosed)
        }
    }

    @Synchronized
    private fun remember(id: String, disclosed: Boolean) {
        recent[id] = Result(disclosed)
    }

    @Synchronized
    private fun known(id: String): Boolean? = recent[id]
        ?.takeIf { System.nanoTime() - it.savedAt < lifetime }?.disclosed

    private fun youtubeId(item: StreamInfoItem): String? {
        if (item.serviceId != ServiceList.YouTube.serviceId) return null
        return try {
            ServiceList.YouTube.streamLHFactory.getId(item.url)
        } catch (_: Exception) {
            null
        }
    }

    /** Search can only use labels supplied on the row or already in the watch cache. */
    @JvmStatic
    fun searchResults(items: List<org.schabi.newpipe.extractor.InfoItem>, enabled: Boolean) =
        if (!enabled) items else items.filterNot { it is StreamInfoItem && isDisclosed(it) }

    @JvmStatic
    fun isDisclosed(item: StreamInfoItem): Boolean {
        if (item.isAiDisclosed) {
            youtubeId(item)?.let { remember(it, true) }
            return true
        }
        if (synchronized(this) { recent.isEmpty() }) return false
        return youtubeId(item)?.let(::known) == true
    }

    /** Walk in recommendation order. Do not enqueue a failed or timed-out lookup unchecked. */
    internal fun firstAllowed(
        candidates: List<StreamInfoItem>,
        lookup: (String) -> Single<Boolean> = ::requestDisclosure,
    ): Maybe<StreamInfoItem> = Maybe.defer {
        var budget = MAX_LOOKUPS
        Observable.fromIterable(candidates).concatMapMaybe { item ->
            if (item.serviceId != ServiceList.YouTube.serviceId) {
                return@concatMapMaybe Maybe.just(item)
            }
            val id = youtubeId(item) ?: return@concatMapMaybe Maybe.empty()
            if (item.isAiDisclosed) {
                remember(id, true)
                return@concatMapMaybe Maybe.empty()
            }
            when (known(id)) {
                true -> Maybe.empty()
                false -> Maybe.just(item)
                null -> if (budget-- <= 0) Maybe.empty() else {
                    lookup(id).doOnSuccess { remember(id, it) }
                        .filter { !it }.map { item }.onErrorComplete()
                }
            }
        }.firstElement().timeout(5, TimeUnit.SECONDS, Maybe.empty())
    }

    private fun requestDisclosure(id: String): Single<Boolean> = Single.create<Response> { emitter ->
        val body = YoutubeParsingHelper.watchNextBody(
            id, NewPipe.getPreferredLocalization(), NewPipe.getPreferredContentCountry(),
        )
        if (emitter.isDisposed) return@create
        val call = YoutubeParsingHelper.getJsonPostResponseAsync(
            "next", body, YoutubeParsingHelper.getPlayerRequestLocalization(),
            object : Downloader.AsyncCallback {
                override fun onSuccess(response: Response) {
                    emitter.onSuccess(response)
                }

                override fun onError(e: Exception) {
                    emitter.tryOnError(e)
                }
            },
        )
        emitter.setCancellable { call.cancel() }
    }.map { response ->
        check(response.responseCode() in 200..299)
        val next = JsonUtils.toJsonObject(YoutubeParsingHelper.getValidJsonResponseBody(response))
        val current = next.getObject("currentVideoEndpoint").getObject("watchEndpoint")
            .getString("videoId", id)
        check(current == id && next.getObject("contents").has("twoColumnWatchNextResults")) {
            "Missing or unrelated watch metadata"
        }
        YoutubeAiDisclosure.fromWatchNext(next)
    }.subscribeOn(Schedulers.io())
}
