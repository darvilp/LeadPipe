package org.schabi.newpipe

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import org.schabi.newpipe.database.Migrations
import java.io.IOException

/** Device-only. Never copied by settings sync or app preference exports. */
internal object LeadPipeChannels {
    const val DATABASE = Migrations.DB_VER_910
    const val CHANNEL = "channel"
    const val AVAILABLE = "available"
    const val LAST_CHECK = "last_check"
    private const val SKIPPED = "skipped"
    private const val SNOOZE = "snooze"
    private const val DAY = 24 * 60 * 60 * 1000L

    fun prefs(context: Context) = context.getSharedPreferences("leadpipe_updates", Context.MODE_PRIVATE)
    fun experimental(context: Context) = prefs(context).getBoolean(CHANNEL, false)
    fun enabled(context: Context) = PreferenceManager.getDefaultSharedPreferences(context)
        .getBoolean(context.getString(R.string.update_app_key), false)

    fun select(context: Context, experimental: Boolean) {
        prefs(context).edit {
            putBoolean(CHANNEL, experimental)
            remove(LAST_CHECK)
            remove(SKIPPED)
            remove(SNOOZE)
        }
        clearAlert(context)
        if (enabled(context)) NewVersionWorker.enqueueNewVersionCheckingWork(context, true)
    }

    fun clearAlert(context: Context) {
        prefs(context).edit { remove(AVAILABLE) }
        NotificationManagerCompat.from(context).cancel(2000)
    }

    fun dismiss(context: Context, version: String, skip: Boolean) {
        prefs(context).edit {
            if (skip) putString(SKIPPED, version)
            else putLong(SNOOZE, System.currentTimeMillis() + DAY)
        }
        clearAlert(context)
    }

    fun shouldAlert(context: Context, version: String): Boolean {
        val saved = prefs(context)
        return enabled(context) && saved.getString(SKIPPED, null) != version &&
            saved.getLong(SNOOZE, 0) <= System.currentTimeMillis()
    }

    fun initialChannel(saved: Boolean?, releases: List<LeadPipeRelease>, installed: String): Boolean? =
        saved ?: releases.singleOrNull { it.version == installed }?.experimental

    fun latest(context: Context): LeadPipeRelease {
        val saved = prefs(context)
        val previous = experimental(context).takeIf { saved.contains(CHANNEL) }
        val installed = BuildConfig.VERSION_NAME
        val releases = mutableListOf<LeadPipeRelease>()
        if (previous != false) {
            val recent = NewVersionWorker.latestReleaseResponse(recent = true)
            releases += LeadPipeRelease.recent(recent.responseBody(), Build.SUPPORTED_ABIS)
        }
        // Stable can be older than the entire first page of prereleases.
        if (releases.none { !it.experimental }) {
            val stable = NewVersionWorker.latestReleaseResponse()
            LeadPipeRelease.fromJson(stable.responseBody(), Build.SUPPORTED_ABIS)?.let { releases += it }
        }
        // Promotion reuses the same APK. Only infer the default from a published matching tag.
        val initial = initialChannel(previous, releases, installed)
        if (initial != null && !saved.contains(CHANNEL)) {
            saved.edit { putBoolean(CHANNEL, initial) }
        }
        val channel = experimental(context)
        val release = LeadPipeRelease.select(releases, channel, installed, DATABASE)
            ?: throw IOException("No published LeadPipe releases")
        if (release.compareToInstalled(installed) == null) throw IOException("Unknown installed version")
        if (channel != experimental(context)) throw IOException("Release channel changed")
        saved.edit { putLong(LAST_CHECK, System.currentTimeMillis()) }
        if (release.compareToInstalled(installed) != 1 || !release.supportsDatabase(DATABASE) ||
            release.downloadUrl == null) clearAlert(context)
        return release
    }
}
