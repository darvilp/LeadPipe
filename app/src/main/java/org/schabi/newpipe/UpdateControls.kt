package org.schabi.newpipe

import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateUtils
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.preference.Preference
import com.google.android.material.snackbar.Snackbar
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.settings.UpdateSettingsFragment

/** Show the same update status on touch and D-pad devices without exporting the preference. */
internal class UpdateControls(private val fragment: UpdateSettingsFragment) :
    DefaultLifecycleObserver, SharedPreferences.OnSharedPreferenceChangeListener {
    private val context = fragment.requireContext()
    private val channel = Preference(context)
    private val check = fragment.requirePreference(R.string.manual_update_key)
    private val saved = LeadPipeChannels.prefs(context)

    init {
        channel.setTitle(R.string.lp_release_channel)
        channel.isIconSpaceReserved = false
        channel.order = -1
        channel.setOnPreferenceClickListener {
            val choices = arrayOf(context.getString(R.string.lp_stable_description),
                context.getString(R.string.lp_experimental_description))
            AlertDialog.Builder(context)
                .setTitle(R.string.lp_release_channel)
                .setSingleChoiceItems(choices, if (LeadPipeChannels.experimental(context)) 1 else 0) { dialog, index ->
                    LeadPipeChannels.select(context, index == 1)
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            true
        }
        fragment.preferenceScreen.addPreference(channel)
        fragment.requirePreference(R.string.update_app_key).apply {
            setTitle(R.string.lp_automatic_checks)
            setSummary(R.string.lp_automatic_summary)
        }
        fragment.lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        saved.registerOnSharedPreferenceChangeListener(this)
        refresh()
    }

    override fun onStop(owner: LifecycleOwner) {
        saved.unregisterOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) = refresh()

    private fun refresh() {
        channel.summary = context.getString(R.string.lp_channel_installed,
            context.getString(channelName(context)), BuildConfig.VERSION_NAME)
        val last = saved.getLong(LeadPipeChannels.LAST_CHECK, 0L)
        val available = saved.getString(LeadPipeChannels.AVAILABLE, null)
        check.summary = when {
            available != null && available != BuildConfig.VERSION_NAME ->
                context.getString(R.string.lp_available, available)
            last > 0 -> context.getString(R.string.lp_checked, DateUtils.getRelativeTimeSpanString(last))
            else -> context.getString(R.string.manual_update_description)
        }
    }
}

internal fun channelName(context: Context) =
    if (LeadPipeChannels.experimental(context)) R.string.lp_experimental else R.string.lp_stable

/** No notification drawer is required on TV. Never take focus away from the player. */
internal class TvUpdateBanner(private val activity: MainActivity) :
    DefaultLifecycleObserver, SharedPreferences.OnSharedPreferenceChangeListener {
    private val prefs = LeadPipeChannels.prefs(activity)
    private var shown: String? = null

    init {
        activity.lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) {
        prefs.registerOnSharedPreferenceChangeListener(this)
        show()
    }

    override fun onPause(owner: LifecycleOwner) {
        prefs.unregisterOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (key == LeadPipeChannels.AVAILABLE) show()
    }

    private fun show() {
        val version = prefs.getString(LeadPipeChannels.AVAILABLE, null) ?: return
        if (shown == version || version == BuildConfig.VERSION_NAME ||
            PlayerHolder.getInstance().isPlayerOpen || !LeadPipeChannels.shouldAlert(activity, version)) return
        shown = version
        Snackbar.make(activity.findViewById(android.R.id.content),
            activity.getString(R.string.lp_available, version), Snackbar.LENGTH_LONG)
            .setAction(R.string.leadpipe_updates) { NewVersionWorker.checkForUpdatesManually(activity) }
            .show()
    }
}
