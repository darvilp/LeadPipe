package org.schabi.newpipe.settings

import android.content.SharedPreferences
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.settings.SettingsMode
import org.schabi.newpipe.sync.settings.SettingsStore
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync

/** Mark inherited preferences without replacing their summaries, actions or existing icons. */
internal object LinkedSettings {
    @JvmStatic
    fun observe(fragment: BasePreferenceFragment) {
        val owner = fragment.viewLifecycleOwner
        val context = fragment.requireContext().applicationContext
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val paired = withContext(Dispatchers.IO) {
                    SubscriptionSync.pairedDevices(context).mapNotNull { peer ->
                        runCatching {
                            val store = SettingsStore(context, peer)
                            val state = store.state()
                            if (state.policy.mode != SettingsMode.RECEIVE) null else store to state
                        }.getOrNull()
                    }
                }
                val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                val marks = mutableMapOf<String, () -> Unit>()
                val rows = mutableListOf<Preference>()
                for ((store, state) in paired) {
                    val owned = mutableSetOf<Preference>()
                    for ((key, value) in state.accepted) {
                        val pref = fragment.findPreference<Preference>(key.removeSuffix("_set")) ?: continue
                        if (pref.icon != null) continue
                        val field = store.registry.all.getValue(key)
                        owned.add(pref)
                        marks[key] = {
                            val local = state.policy.allowOverrides &&
                                (key in state.overrides || field.read(prefs) != value.items)
                            if (local) pref.icon = null else pref.setIcon(R.drawable.ic_linked_setting)
                        }
                        marks.getValue(key).invoke()
                    }
                    if (owned.isEmpty()) continue
                    val row = Preference(fragment.requireContext()).apply {
                        setIcon(R.drawable.ic_linked_setting)
                        title = fragment.getString(R.string.sync_linked, store.peer.name.ifBlank { store.peer.id.take(8) })
                        setSummary(R.string.sync_linked_help)
                        setOnPreferenceClickListener {
                            fragment.parentFragmentManager.beginTransaction()
                                .replace(R.id.settings_fragment_holder, DeviceSettingsFragment.create(store.peer.id))
                                .addToBackStack(null).commit()
                            true
                        }
                    }
                    fragment.preferenceScreen.addPreference(row)
                    rows.add(row)
                }
                if (marks.isEmpty()) return@repeatOnLifecycle
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> marks[key]?.invoke() }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                try {
                    awaitCancellation()
                } finally {
                    prefs.unregisterOnSharedPreferenceChangeListener(listener)
                    rows.forEach(fragment.preferenceScreen::removePreference)
                    marks.keys.forEach { fragment.findPreference<Preference>(it.removeSuffix("_set"))?.icon = null }
                }
            }
        }
    }
}
