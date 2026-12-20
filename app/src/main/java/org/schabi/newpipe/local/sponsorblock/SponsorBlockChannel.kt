package org.schabi.newpipe.local.sponsorblock

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.utils.ServiceScopedId
import java.net.URI

/** Only stable uploader IDs can opt out. The saved name is for the settings list alone. */
class SponsorBlockChannel private constructor(val key: String, private val name: String) {
    fun isExcluded(context: Context): Boolean =
        entries(context).any { it.substringBefore('\n') == key }

    fun setExcluded(context: Context, excluded: Boolean) {
        val values = updatedEntries(entries(context), excluded)
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putStringSet(context.getString(R.string.sponsor_block_channel_exceptions_key), values)
        }
    }

    // Never mutate the set owned by SharedPreferences. Replace by ID even after a rename.
    internal fun updatedEntries(current: Set<String>, excluded: Boolean): Set<String> {
        val result = current.filterTo(mutableSetOf()) { it.substringBefore('\n') != key }
        if (excluded) result.add("$key\n$name")
        return result
    }

    companion object {
        private val youtubeId = Regex("UC[A-Za-z0-9_-]{22}")
        private val biliId = Regex("[1-9][0-9]*")
        private val youtubeHosts = setOf(
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
        )

        @JvmStatic
        fun fromStream(info: StreamInfo?): SponsorBlockChannel? = info?.let {
            resolve(it.serviceId, it.uploaderUrl, it.uploaderName)
        }

        @JvmStatic
        fun fromChannel(info: ChannelInfo?): SponsorBlockChannel? = info?.let {
            resolve(it.serviceId, it.url, it.name, it.id)
        }

        internal fun resolve(
            serviceId: Int,
            url: String?,
            name: String?,
            channelId: String? = null,
        ): SponsorBlockChannel? {
            val pattern = when (serviceId) {
                ServiceList.YouTube.serviceId -> youtubeId
                ServiceList.BiliBili.serviceId -> biliId
                else -> return null
            }
            val id = channelId?.takeIf(pattern::matches)
                ?: uploaderId(serviceId, url)?.takeIf(pattern::matches)
                ?: return null
            val key = ServiceScopedId.of(serviceId, id) ?: return null
            return SponsorBlockChannel(key, name.orEmpty().trim().replace('\n', ' '))
        }

        private fun uploaderId(serviceId: Int, url: String?): String? {
            if (url.isNullOrBlank()) return null
            val uri = try {
                URI.create(url)
            } catch (_: IllegalArgumentException) {
                return null
            }
            if (uri.scheme != "https" && uri.scheme != "http") return null
            val path = uri.rawPath?.trimEnd('/') ?: return null
            return when {
                serviceId == ServiceList.YouTube.serviceId && uri.host?.lowercase() in youtubeHosts
                    && path.startsWith("/channel/") -> path.removePrefix("/channel/")
                serviceId == ServiceList.BiliBili.serviceId
                    && uri.host.equals("space.bilibili.com", true) -> path.removePrefix("/")
                else -> null
            }
        }

        @JvmStatic
        fun entries(context: Context): Set<String> =
            PreferenceManager.getDefaultSharedPreferences(context)
                .getStringSet(
                    context.getString(R.string.sponsor_block_channel_exceptions_key), emptySet(),
                ).orEmpty()

        @JvmStatic
        fun label(entry: String): String {
            val name = entry.substringAfter('\n', "")
            val key = entry.substringBefore('\n')
            return if (name.isBlank()) key else "$name\n$key"
        }
    }
}
