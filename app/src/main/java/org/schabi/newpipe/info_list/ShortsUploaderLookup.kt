package org.schabi.newpipe.info_list

import androidx.collection.LruCache
import com.grack.nanojson.JsonParser
import io.reactivex.rxjava3.core.Maybe
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.schabi.newpipe.DownloaderImpl
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.concurrent.TimeUnit.SECONDS

/** Resolves missing bylines on visible YouTube Shorts search results using public oEmbed data. */
internal class ShortsUploaderLookup(private val client: OkHttpClient) {
    private val names = LruCache<String, String>(128)

    fun load(item: StreamInfoItem): Maybe<String> {
        if (item.serviceId != ServiceList.YouTube.serviceId || !item.isShortFormContent ||
            item.uploaderName.isNotEmpty()
        ) return Maybe.empty()

        val links = YoutubeStreamLinkHandlerFactory.getInstance()
        val id = try {
            links.getId(item.url)
        } catch (_: ParsingException) {
            return Maybe.empty()
        } catch (_: IllegalArgumentException) {
            return Maybe.empty()
        }

        return Maybe.defer {
            val cached = names[id]
            if (cached != null) {
                return@defer if (cached.isEmpty()) Maybe.empty() else Maybe.just(cached)
            }

            val url = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
                .addQueryParameter("url", links.getUrl(id))
                .addQueryParameter("format", "json")
                .build()
            Maybe.create { result ->
                val call = client.newCall(Request.Builder().url(url).build())
                call.timeout().timeout(5, SECONDS)
                result.setCancellable { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = result.onComplete()

                    override fun onResponse(call: Call, response: Response) {
                        val name = response.use {
                            if (it.isSuccessful) {
                                runCatching {
                                    JsonParser.`object`().from(it.body.string())
                                        .getString("author_name")?.trim()
                                }.getOrNull()
                            } else {
                                // YouTube oEmbed cannot resolve videos that disallow embedding.
                                if (it.code == 401 || it.code == 404) names.put(id, "")
                                null
                            }
                        }
                        if (name.isNullOrEmpty()) {
                            result.onComplete()
                        } else {
                            names.put(id, name)
                            result.onSuccess(name)
                        }
                    }
                })
            }
        }
    }

    companion object {
        @get:JvmStatic
        val shared by lazy {
            ShortsUploaderLookup(DownloaderImpl.getInstance().client.newBuilder()
                .cookieJar(CookieJar.NO_COOKIES)
                .followRedirects(false)
                .build())
        }
    }
}
