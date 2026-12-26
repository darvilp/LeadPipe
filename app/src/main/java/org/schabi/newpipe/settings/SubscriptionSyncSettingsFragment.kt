package org.schabi.newpipe.settings

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.CheckBox
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.R
import org.schabi.newpipe.cast.CastController
import org.schabi.newpipe.cast.CastReceiver
import org.schabi.newpipe.sync.subscriptions.DiscoveredSubscriptionPeer
import org.schabi.newpipe.sync.subscriptions.SubscriptionFolder
import org.schabi.newpipe.sync.settings.SettingsSync
import org.schabi.newpipe.sync.ForegroundSync
import org.schabi.newpipe.sync.subscriptions.SubscriptionForeground
import org.schabi.newpipe.sync.subscriptions.SubscriptionLan
import org.schabi.newpipe.sync.subscriptions.SubscriptionPeer
import org.schabi.newpipe.sync.subscriptions.SubscriptionSharing
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync
import org.schabi.newpipe.sync.subscriptions.SubscriptionTls

class SubscriptionSyncSettingsFragment : PreferenceFragmentCompat() {
    private var lan: SubscriptionLan? = null
    private var manual = false
    private var lanStartup: Job? = null
    private var pairingDialog: AlertDialog? = null
    private var devices = emptyList<DiscoveredSubscriptionPeer>()
    private var busy = false
    private lateinit var status: Preference
    private lateinit var enable: Preference
    private lateinit var pause: Preference
    private lateinit var toggleLan: Preference
    private var pairingTimer: Job? = null
    private var openPairing = false
    private lateinit var paired: PreferenceCategory
    private lateinit var lanCategory: PreferenceCategory
    private lateinit var nasCategory: PreferenceCategory
    private lateinit var allowPairing: Preference
    private lateinit var nearby: PreferenceCategory
    private lateinit var folder: Preference
    private lateinit var folderSync: Preference
    private lateinit var purge: Preference

    private val folderPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val uri = data.data ?: return@registerForActivityResult
        work {
            val context = requireContext().applicationContext
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            check(data.flags and flags == flags) { getString(R.string.subscription_sync_folder_access) }
            withContext(Dispatchers.IO) {
                context.contentResolver.takePersistableUriPermission(uri, flags)
                SubscriptionSync.setDirectory(context, uri)
            }
            getString(R.string.subscription_sync_folder_ready)
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val screen = preferenceManager.createPreferenceScreen(requireContext())
        screen.setTitle(R.string.subscription_sync_paired)
        preferenceScreen = screen
        openPairing = savedInstanceState == null &&
            requireActivity().intent.getBooleanExtra(SettingsActivity.EXTRA_PAIR_DEVICE, false)
        allowPairing = action(R.string.subscription_sync_pair) {
            if (lan?.pairingOnly == true) {
                stopLan()
                status.summary = null
            } else startLan(pairing = true)
            render()
        }.also(screen::addPreference)
        nearby = PreferenceCategory(requireContext()).apply {
            setTitle(R.string.subscription_sync_nearby)
        }.also(screen::addPreference)
        status = Preference(requireContext()).apply {
            isSelectable = false
            isVisible = false
        }.also(screen::addPreference)
        paired = PreferenceCategory(requireContext()).apply {
            setTitle(R.string.device_saved)
        }.also(screen::addPreference)
        val context = requireContext().applicationContext
        SwitchPreferenceCompat(requireContext()).apply {
            key = getString(R.string.cast_receiver_enabled_key)
            setTitle(R.string.cast_receiver_title)
            setSummary(R.string.cast_receiver_summary)
            setDefaultValue(CastReceiver.isEnabledByUser(context))
            setOnPreferenceChangeListener { _, newValue ->
                CastReceiver.setEnabled(context, newValue as Boolean)
                render()
                true
            }
        }.also(screen::addPreference)
        PreferenceCategory(requireContext()).apply {
            setTitle(R.string.subscription_sync_title)
        }.also(screen::addPreference)
        enable = action(R.string.subscription_sync_enable) {
            work {
                val context = requireContext().applicationContext
                withContext(Dispatchers.IO) { SubscriptionSync.enable(context) }
                SubscriptionForeground.refresh()
                getString(R.string.subscription_sync_ready)
            }
        }.also(screen::addPreference)
        pause = action(R.string.subscription_sync_pause) {
            stopLan()
            work {
                val context = requireContext().applicationContext
                withContext(Dispatchers.IO) { SubscriptionSync.pause(context) }
                SubscriptionForeground.refresh()
                getString(R.string.subscription_sync_paused)
            }
        }.also(screen::addPreference)
        pause.setSummary(R.string.subscription_sync_pause_summary)
        lanCategory = PreferenceCategory(requireContext()).apply {
            setTitle(R.string.subscription_sync_lan)
        }.also(screen::addPreference)
        toggleLan = action(R.string.subscription_sync_start_lan) {
            if (!manual) startLan(pairing = false) else {
                stopLan()
                status.setSummary(R.string.subscription_sync_lan_stopped)
                render()
            }
        }.also(lanCategory::addPreference)
        toggleLan.setSummary(R.string.subscription_sync_lan_summary)
        nasCategory = PreferenceCategory(requireContext()).apply {
            setTitle(R.string.subscription_sync_nas)
        }.also(screen::addPreference)
        folder = action(R.string.subscription_sync_folder) {
            try {
                folderPicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                ))
            } catch (_: android.content.ActivityNotFoundException) {
                status.setSummary(R.string.subscription_sync_picker_missing)
            }
        }.also(nasCategory::addPreference)
        folderSync = action(R.string.subscription_sync_folder_now, ::syncFolder).also(nasCategory::addPreference)
        folderSync.setSummary(R.string.subscription_sync_folder_warning)
        purge = action(R.string.subscription_sync_purge, ::confirmPurge).also(screen::addPreference)
        purge.setSummary(R.string.subscription_sync_purge_summary)
        render()
    }

    override fun onStart() {
        super.onStart()
        requireActivity().setTitle(R.string.subscription_sync_paired)
        if (openPairing) {
            openPairing = false
            startLan(pairing = true)
        }
        render()
    }

    override fun onStop() {
        if (lan != null || manual) status.summary = null
        stopLan()
        super.onStop()
    }

    private fun action(title: Int, click: () -> Unit) = Preference(requireContext()).apply {
        setTitle(title)
        setOnPreferenceClickListener { click(); true }
    }

    private fun render() {
        val context = requireContext().applicationContext
        val enabled = SubscriptionSync.isEnabled(context)
        enable.isVisible = !enabled
        enable.isEnabled = !busy
        pause.isVisible = enabled
        pause.isEnabled = !busy
        val pairing = lan?.pairingOnly == true
        val syncing = manual
        status.isVisible = !status.summary.isNullOrEmpty()
        lanCategory.isVisible = enabled
        toggleLan.setTitle(if (syncing) R.string.subscription_sync_stop_lan else R.string.subscription_sync_start_lan)
        toggleLan.isEnabled = !busy && !pairing
        nasCategory.isVisible = enabled
        purge.isEnabled = !busy
        allowPairing.setTitle(if (pairing) R.string.device_stop_pairing else R.string.subscription_sync_pair)
        allowPairing.setSummary(if (pairing) R.string.device_searching else R.string.device_pair_help)
        allowPairing.isEnabled = !busy && !syncing
        val saved = SubscriptionSync.pairedDevices(context)
        val candidates = devices.filter { device -> saved.none { it.id == device.id } }
        nearby.isVisible = pairing && candidates.isNotEmpty()
        nearby.removeAll()
        if (pairing) for (device in candidates) {
            nearby.addPreference(action(R.string.subscription_sync_pair) { connect(device) }.apply {
                title = device.name
                summary = device.id.take(8)
            })
        }
        paired.isVisible = saved.isNotEmpty()
        paired.removeAll()
        for (peer in saved) {
            val found = devices.firstOrNull { it.id == peer.id }
            val label = peer.name.ifBlank { found?.name.orEmpty() }
            val name = listOf(label, peer.id.take(8)).filter(String::isNotBlank).joinToString(" · ")
            val remote = getString(if (peer.allowRemote) R.string.device_remote_allowed else R.string.device_remote_off)
            paired.addPreference(action(R.string.subscription_sync_paired) { showPeer(name, peer) }.apply {
                title = name
                summary = listOfNotNull(remote, sharingLabel(peer.sharing),
                    if (SubscriptionSync.hasPreview(context, peer)) getString(R.string.subscriptions_preview) else null,
                    if (syncing && found != null && peer.sharing != SubscriptionSharing.PAUSED)
                        getString(R.string.subscription_sync_now) else null)
                    .joinToString(" · ")
                isEnabled = !busy
            })
        }
        val directory = SubscriptionSync.directory(context)
        folder.summary = directory?.lastPathSegment ?: getString(R.string.subscription_sync_folder_unset)
        folder.isEnabled = !busy
        folderSync.isEnabled = directory != null && !busy
    }

    private fun startLan(pairing: Boolean) {
        val context = requireContext().applicationContext
        if (lan != null || lanStartup?.isActive == true || (!pairing && !SubscriptionSync.isEnabled(context))) return
        if (!pairing) {
            manual = true
            status.setSummary(R.string.subscription_sync_lan_started)
            SubscriptionForeground.attach(ForegroundSync.ALL) { message ->
                if (message != null) status.summary = message
                devices = SubscriptionForeground.requests
                render()
            }
            render()
            return
        }
        lanStartup = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val tls = withContext(Dispatchers.IO) { SubscriptionTls.load() }
                if (!viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
                val session = SubscriptionSync.deviceSession(context)
                val connection = SubscriptionLan(context, session, tls,
                    onDevices = { devices = it; render() },
                    onStatus = {
                        status.summary = it
                        render()
                    },
                    onPairing = ::confirmPair,
                    pairingOnly = true,
                    onPaired = { stopLan(); render() }
                )
                lan = connection
                connection.allowPairing()
                pairingTimer = viewLifecycleOwner.lifecycleScope.launch {
                    delay(120_000L)
                    if (lan === connection) {
                        stopLan()
                        status.setSummary(R.string.device_pairing_expired)
                        render()
                    }
                }
                connection.start()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                stopLan()
                status.summary = failure.message ?: getString(R.string.subscription_sync_failed)
            }
            render()
        }
    }

    private fun stopLan() {
        if (manual) {
            manual = false
            SubscriptionForeground.detach(ForegroundSync.ALL)
        }
        pairingTimer?.cancel()
        pairingTimer = null
        lanStartup?.cancel()
        lanStartup = null
        lan?.close()
        lan = null
        devices = emptyList()
        pairingDialog?.dismiss()
        pairingDialog = null
    }

    private fun sharingLabel(mode: SubscriptionSharing) = getString(mode.label())

    private fun showPeer(name: String, peer: SubscriptionPeer) {
        val device = devices.firstOrNull { it.id == peer.id }
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        val remote = if (peer.allowRemote) R.string.device_block_remote else R.string.device_allow_remote
        actions += getString(remote) to { update(peer, peer.copy(allowRemote = !peer.allowRemote)) }
        actions += getString(R.string.device_sharing, sharingLabel(peer.sharing)) to {
            parentFragmentManager.beginTransaction()
                .replace(R.id.settings_fragment_holder, DeviceSubscriptionsFragment.create(peer.id))
                .addToBackStack(null).commit()
            Unit
        }
        actions += getString(R.string.sync_preferences) to {
            parentFragmentManager.beginTransaction()
                .replace(R.id.settings_fragment_holder, DeviceSettingsFragment.create(peer.id))
                .addToBackStack(null).commit()
            Unit
        }
        if (device != null && manual && peer.sharing != SubscriptionSharing.PAUSED) {
            actions += getString(R.string.subscription_sync_now) to { connect(device) }
        }
        actions += getString(R.string.subscription_sync_forget) to {
            AlertDialog.Builder(requireContext())
                .setTitle(name)
                .setMessage(R.string.device_forget_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.subscription_sync_forget) { _, _ ->
                    stopLan()
                    update(peer, null)
                }.show()
            Unit
        }
        AlertDialog.Builder(requireContext())
            .setTitle(name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, index -> actions[index].second() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun update(previous: SubscriptionPeer, next: SubscriptionPeer?) = work {
        val context = requireContext().applicationContext
        // Leaving Settings during the disk write must not leave an open, revoked connection.
        withContext(NonCancellable) {
            withContext(Dispatchers.IO) { SubscriptionSync.changePeer(context, previous, next) }
            if (next?.allowRemote != true) CastReceiver.revokeAccess(previous.id)
            if (next == null) {
                CastController.forget(context, previous.id)
                SettingsSync.refresh()
                SubscriptionForeground.refresh()
            }
        }
        when {
            next == null -> context.getString(R.string.subscription_sync_forgotten)
            next.allowRemote && !previous.allowRemote && !CastReceiver.isEnabledByUser(context) ->
                context.getString(R.string.device_receiver_paused)
            next.sharing != previous.sharing && next.sharing != SubscriptionSharing.PAUSED &&
                !SubscriptionSync.isEnabled(context) -> context.getString(R.string.device_sync_paused)
            else -> context.getString(R.string.device_saved_permissions)
        }
    }

    private fun connect(device: DiscoveredSubscriptionPeer) {
        if (manual) return SubscriptionForeground.syncNow(device.id)
        val connection = lan
        if (connection == null) {
            status.setSummary(R.string.subscription_sync_lan_unavailable)
            return
        }
        runCatching { connection.connect(device) }.onFailure {
            status.summary = it.message ?: getString(R.string.subscription_sync_failed)
        }
    }

    private fun confirmPair(name: String, code: String, decide: (Boolean, Boolean) -> Unit) {
        if (pairingDialog != null || lan?.pairingOnly != true) {
            decide(false, false)
            return
        }
        val access = CheckBox(requireContext()).apply {
            setText(R.string.device_pair_control)
            isChecked = CastReceiver.isEnabledByUser(context)
        }
        pairingDialog = AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.device_pair_with, name))
            .setMessage(getString(R.string.subscription_sync_compare, code))
            .setView(access)
            .setPositiveButton(R.string.subscription_sync_match) { _, _ -> decide(true, access.isChecked) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> decide(false, false) }
            .setOnCancelListener { decide(false, false) }
            .setOnDismissListener { pairingDialog = null }
            .show()
    }

    private fun syncFolder() = work {
        val context = requireContext().applicationContext
        val uri = SubscriptionSync.directory(context) ?: return@work null
        val result = withContext(Dispatchers.IO) {
            SubscriptionFolder.sync(context, SubscriptionSync.session(context), uri)
        }
        getString(R.string.subscription_sync_nas_result, result.applied, result.skipped, result.unreadable)
    }

    private fun confirmPurge() {
        work {
            val context = requireContext().applicationContext
            val count = withContext(Dispatchers.IO) { SubscriptionSync.purgeCount(context) }
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.subscription_sync_purge)
                .setMessage(resources.getQuantityString(R.plurals.subscription_sync_purge_confirm, count, count))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.subscription_sync_purge) { _, _ ->
                    stopLan()
                    work {
                        val removed = withContext(Dispatchers.IO) { SubscriptionSync.purge(context, confirmedCount = count) }
                        SubscriptionForeground.refresh()
                        resources.getQuantityString(R.plurals.subscription_sync_purged, removed, removed)
                    }
                }
                .show()
            null
        }
    }

    private fun work(block: suspend () -> String?) {
        if (busy) return
        busy = true
        render()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                block()?.let { status.summary = it }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                status.summary = failure.message ?: getString(R.string.subscription_sync_failed)
            } finally {
                busy = false
                if (isAdded) render()
            }
        }
    }
}
