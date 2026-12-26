package org.schabi.newpipe.settings

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.settings.Field
import org.schabi.newpipe.sync.settings.Format
import org.schabi.newpipe.sync.settings.Section
import org.schabi.newpipe.sync.settings.SettingValue
import org.schabi.newpipe.sync.settings.SettingsMode
import org.schabi.newpipe.sync.settings.SettingsPolicy
import org.schabi.newpipe.sync.settings.SettingsReview
import org.schabi.newpipe.sync.settings.SettingsStore
import org.schabi.newpipe.sync.settings.SettingsSync
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync
import java.text.DateFormat
import java.util.Date

class DeviceSettingsFragment : PreferenceFragmentCompat() {
    private val id get() = requireNotNull(requireArguments().getString(DEVICE))
    private var refreshJob: Job? = null
    private var message: String? = null
    private var busy = false
    private var dialog: AlertDialog? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
    }

    override fun onStart() {
        super.onStart()
        SettingsSync.attach(id) { status ->
            if (status != null) message = status
            reload()
        }
        reload()
    }

    override fun onStop() {
        SettingsSync.detach(id)
        dialog?.dismiss()
        super.onStop()
    }

    private fun reload() {
        if (busy || view == null) return
        refreshJob?.cancel()
        val context = requireContext().applicationContext
        val device = id
        refreshJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val (store, review) = withContext(Dispatchers.IO) {
                    val peer = requireNotNull(SubscriptionSync.peer(context, device))
                    SettingsStore(context, peer).let { it to it.review() }
                }
                requireActivity().title = getString(R.string.sync_preferences) + " · " +
                    store.peer.name.ifBlank { device.take(8) }
                render(store, review)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                preferenceScreen.removeAll()
                row(R.string.sync_peer_failed)
            }
        }
    }

    private fun edit(action: () -> Unit) {
        if (busy) return
        busy = true
        refreshJob?.cancel()
        message = null
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                SettingsSync.refresh()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                message = error.message ?: getString(R.string.sync_peer_failed)
            } finally {
                busy = false
                if (isAdded) reload()
            }
        }
    }

    private fun row(title: Int, detail: String? = null, click: (() -> Unit)? = null) =
        Preference(requireContext()).apply {
            setTitle(title)
            summary = detail
            isSelectable = click != null
            if (click != null) setOnPreferenceClickListener { click(); true }
        }.also(preferenceScreen::addPreference)

    private fun heading(title: Int) {
        preferenceScreen.addPreference(PreferenceCategory(requireContext()).apply { setTitle(title) })
    }

    private fun toggle(title: Int, detail: Int, value: Boolean, onChange: (Boolean) -> Unit) {
        preferenceScreen.addPreference(SwitchPreferenceCompat(requireContext()).apply {
            isPersistent = false
            setTitle(title)
            setSummary(detail)
            isChecked = value
            setOnPreferenceChangeListener { _, newValue -> onChange(newValue as Boolean); true }
        })
    }

    private fun render(store: SettingsStore, review: SettingsReview) {
        preferenceScreen.removeAll()
        val state = review.state
        val policy = state.policy
        val mode = policy.mode
        fun save(next: SettingsPolicy) = edit { store.configure(next, state.generation) }
        row(R.string.sync_relationship, getString(mode.title())) {
            dialog = AlertDialog.Builder(requireContext()).setTitle(R.string.sync_relationship)
                .setSingleChoiceItems(SettingsMode.entries.map { getString(it.title()) }.toTypedArray(),
                    mode.ordinal) { list, index ->
                    list.dismiss()
                    val selected = SettingsMode.entries[index]
                    if (mode == selected) return@setSingleChoiceItems
                    val next = policy.copy(mode = selected, automatic = false, allowOverrides = true)
                    if (mode == SettingsMode.OFF) save(next)
                    else dialog = AlertDialog.Builder(requireContext())
                        .setMessage(if (selected == SettingsMode.OFF) R.string.sync_independent_confirm
                            else R.string.sync_change_confirm)
                        .setPositiveButton(android.R.string.ok) { _, _ -> save(next) }
                        .setNegativeButton(android.R.string.cancel, null).show()
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
        if (message != null) row(R.string.subscription_sync_status, message)
        row(when (mode) {
            SettingsMode.OFF -> R.string.sync_help_off
            SettingsMode.SHARE -> R.string.sync_help_both
            SettingsMode.SEND, SettingsMode.COPY_TO -> R.string.sync_help_give
            else -> R.string.sync_help_follow
        })
        if (mode == SettingsMode.OFF) return
        if (state.pending.isNotEmpty()) {
            val changes = review.changes.size
            val local = review.overrides.size
            val summary = getString(R.string.sync_summary,
                resources.getQuantityString(R.plurals.sync_changes, changes, changes),
                resources.getQuantityString(R.plurals.sync_local_overrides, local, local))
            row(R.string.sync_review, summary) {
                preview(store, review)
            }
        }
        if (mode != SettingsMode.COPY_FROM || state.pending.isEmpty()) {
            val ready = SettingsSync.available(id)
            val tip = getString(if (ready) R.string.sync_available else R.string.sync_not_found)
            val last = if (state.lastExchange == 0L) "" else "\n" + getString(R.string.sync_last,
                DateFormat.getDateTimeInstance().format(Date(state.lastExchange)))
            row(R.string.subscription_sync_now, tip + last) { SettingsSync.syncNow(id) }.isEnabled = ready
        }
        if (!mode.once) toggle(R.string.sync_auto, R.string.sync_auto_detail, policy.automatic) {
            save(policy.copy(automatic = it))
        }
        if (mode == SettingsMode.RECEIVE) {
            toggle(R.string.sync_keep_local, R.string.sync_keep_detail, policy.allowOverrides) {
                save(policy.copy(allowOverrides = it))
            }
            if (review.overrides.isNotEmpty()) {
                heading(R.string.sync_overrides)
                for (key in review.overrides) {
                    val field = store.registry.all[key] ?: continue
                    val inherited = state.accepted[key] ?: continue
                    row(R.string.sync_reset, field.label + " · " + describe(field, inherited)) {
                        dialog = AlertDialog.Builder(requireContext()).setTitle(field.label)
                            .setMessage(getString(R.string.sync_reset) + "\n" + describe(field, inherited))
                            .setPositiveButton(android.R.string.ok) { _, _ -> apply(store, review, key) }
                            .setNegativeButton(android.R.string.cancel, null).show()
                    }
                }
            }
        }
        heading(R.string.sync_options)
        for (section in Section.entries) {
            val fields = store.registry.all.values.filter { it.section == section }
            val count = fields.count { it.key in policy.keys }
            row(section.label, getString(R.string.sync_count, count, fields.size)) {
                val checked = BooleanArray(fields.size) { fields[it].key in policy.keys }
                val choices = AlertDialog.Builder(requireContext()).setTitle(section.label)
                    .setMultiChoiceItems(fields.map { it.label }.toTypedArray(), checked) { _, i, value ->
                        checked[i] = value
                    }
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        val keys = policy.keys.toMutableSet()
                        fields.forEachIndexed { i, field ->
                            if (checked[i]) keys.add(field.key) else keys.remove(field.key)
                        }
                        if (keys != policy.keys) save(policy.copy(keys = keys))
                    }
                    .setNeutralButton(if (count == fields.size) R.string.sync_select_none
                        else R.string.sync_select_all, null)
                    .setNegativeButton(android.R.string.cancel, null).show()
                dialog = choices
                choices.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { button ->
                    val enable = checked.any { !it }
                    checked.indices.forEach { i ->
                        checked[i] = enable
                        choices.listView.setItemChecked(i, enable)
                    }
                    (button as android.widget.Button).setText(if (enable) R.string.sync_select_none
                        else R.string.sync_select_all)
                }
            }
        }
    }

    private fun describe(field: Field, value: SettingValue) = when (field.format) {
        Format.LIST -> resources.getQuantityString(R.plurals.sync_list_count, value.items.size, value.items.size)
        Format.SWITCH -> getString(if (value.items.single().toBoolean()) R.string.sync_on else R.string.sync_off)
        else -> value.items.joinToString().ifEmpty { "—" }
    }

    private fun preview(store: SettingsStore, review: SettingsReview) {
        val lines = review.changes.map { (key, value) ->
            val field = store.registry.all.getValue(key)
            val old = review.before.getValue(key)
            val after = if (field.format == Format.LIST) {
                getString(R.string.sync_delta, (value.items - old.items).size, (old.items - value.items).size)
            } else describe(field, old) + " → " + describe(field, value)
            field.label + "\n" + after
        }
        val detail = lines.joinToString("\n\n").ifBlank { getString(R.string.sync_review_no_changes) }
        dialog = AlertDialog.Builder(requireContext()).setTitle(R.string.sync_review)
            .setMessage(getString(R.string.sync_review_details) + "\n\n" + detail)
            .setPositiveButton(R.string.sync_apply) { _, _ -> apply(store, review) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun apply(store: SettingsStore, review: SettingsReview, reset: String? = null) {
        if (SettingsSync.busyPlaying()) {
            message = getString(R.string.sync_wait_idle)
            reload()
        } else edit { store.apply(review, reset) }
    }

    private fun SettingsMode.title() = when (this) {
        SettingsMode.OFF -> R.string.sync_independent
        SettingsMode.COPY_TO -> R.string.sync_copy_out
        SettingsMode.COPY_FROM -> R.string.sync_copy_in
        SettingsMode.SEND -> R.string.sync_give
        SettingsMode.RECEIVE -> R.string.sync_follow
        SettingsMode.SHARE -> R.string.sync_share
    }

    companion object {
        private const val DEVICE = "device"
        internal fun create(id: String) = DeviceSettingsFragment().apply {
            arguments = Bundle().apply { putString(DEVICE, id) }
        }
    }
}
