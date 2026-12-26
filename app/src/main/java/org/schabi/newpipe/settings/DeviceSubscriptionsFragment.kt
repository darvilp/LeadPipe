package org.schabi.newpipe.settings

import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.subscription.HiddenSubscription
import org.schabi.newpipe.sync.subscriptions.SubscriptionForeground
import org.schabi.newpipe.sync.subscriptions.SubscriptionPeer
import org.schabi.newpipe.sync.subscriptions.SubscriptionPreview
import org.schabi.newpipe.sync.subscriptions.SubscriptionSharing
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync

internal fun SubscriptionSharing.label() = when (this) {
    SubscriptionSharing.PAUSED -> R.string.sync_independent
    SubscriptionSharing.COPY_OUT -> R.string.sync_copy_out
    SubscriptionSharing.COPY_IN -> R.string.sync_copy_in
    SubscriptionSharing.SEND -> R.string.subscriptions_give
    SubscriptionSharing.RECEIVE -> R.string.sync_follow
    SubscriptionSharing.COMBINE -> R.string.subscription_sync_combine
    SubscriptionSharing.SHARED -> R.string.subscriptions_shared
}

class DeviceSubscriptionsFragment : PreferenceFragmentCompat() {
    private val id get() = requireNotNull(requireArguments().getString(DEVICE))
    private var message: String? = null
    private var dialog: AlertDialog? = null
    private var refresh: Job? = null
    private var busy = false

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = preferenceManager.createPreferenceScreen(requireContext())
    }

    override fun onStart() {
        super.onStart()
        SubscriptionForeground.attach(id) {
            if (it != null) message = it
            reload()
        }
        reload()
    }

    override fun onStop() {
        SubscriptionForeground.detach(id)
        dialog?.dismiss()
        super.onStop()
    }

    private fun reload() {
        if (busy || view == null) return
        refresh?.cancel()
        val app = requireContext().applicationContext
        val device = id
        refresh = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val (peer, preview, hidden) = withContext(Dispatchers.IO) {
                    val peer = requireNotNull(SubscriptionSync.peer(app, device))
                    // A stale backup or an unreadable preview must not lock the relationship menu.
                    val incoming = runCatching { SubscriptionSync.preview(app, peer) }
                    Triple(peer, incoming, NewPipeDatabase.getInstance(app).subscriptionDAO().hidden())
                }
                requireActivity().title = getString(R.string.subscriptions_sync) + " · " + peer.name.ifBlank { device.take(8) }
                if (preview.isFailure) message = getString(R.string.subscriptions_stale)
                render(peer, preview.getOrNull(), hidden)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                preferenceScreen.removeAll()
                row(R.string.sync_peer_failed, error.message)
            }
        }
    }

    private fun edit(change: () -> Unit) {
        if (busy) return
        refresh?.cancel()
        busy = true
        message = null
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) { change() }
                    SubscriptionForeground.refresh()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                message = error.message
            } finally {
                busy = false
                if (isAdded) reload()
            }
        }
    }

    private fun row(title: Int, text: String? = null, action: (() -> Unit)? = null) =
        Preference(requireContext()).apply {
            setTitle(title)
            summary = text
            isSelectable = action != null
            if (action != null) setOnPreferenceClickListener { action(); true }
        }.also(preferenceScreen::addPreference)

    private fun toggle(title: Int, detail: Int, value: Boolean, change: (Boolean) -> Unit) {
        preferenceScreen.addPreference(SwitchPreferenceCompat(requireContext()).apply {
            isPersistent = false
            setTitle(title)
            setSummary(detail)
            isChecked = value
            setOnPreferenceChangeListener { _, selected -> change(selected as Boolean); false }
        })
    }

    private fun render(peer: SubscriptionPeer, preview: SubscriptionPreview?, hidden: List<HiddenSubscription>) {
        val app = requireContext().applicationContext
        fun save(next: SubscriptionPeer) = edit { SubscriptionSync.changePeer(app, peer, next) }
        val mode = peer.sharing
        preferenceScreen.removeAll()
        row(R.string.sync_relationship, getString(mode.label())) {
            val modes = listOf(SubscriptionSharing.PAUSED, SubscriptionSharing.COPY_OUT, SubscriptionSharing.COPY_IN,
                SubscriptionSharing.SEND, SubscriptionSharing.RECEIVE, SubscriptionSharing.COMBINE, SubscriptionSharing.SHARED)
            dialog = AlertDialog.Builder(requireContext()).setTitle(R.string.sync_relationship)
                .setSingleChoiceItems(modes.map { getString(it.label()) }.toTypedArray(), modes.indexOf(mode)) { d, i ->
                    d.dismiss()
                    if (modes[i] != mode) {
                        val next = peer.configure(modes[i])
                        if (mode == SubscriptionSharing.PAUSED) save(next)
                        else dialog = AlertDialog.Builder(requireContext()).setTitle(next.sharing.label())
                            .setMessage(R.string.subscriptions_switch).setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok) { _, _ -> save(next) }.show()
                    }
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
        row(when (mode) {
            SubscriptionSharing.PAUSED -> R.string.subscriptions_help_off
            SubscriptionSharing.COMBINE -> R.string.subscriptions_help_combine
            SubscriptionSharing.SEND -> R.string.subscriptions_help_give
            SubscriptionSharing.RECEIVE -> R.string.subscriptions_help_follow
            SubscriptionSharing.SHARED -> R.string.subscriptions_help_shared
            else -> R.string.subscriptions_help_copy
        }).isSingleLineTitle = false
        if (mode == SubscriptionSharing.RECEIVE) {
            toggle(R.string.sync_keep_local, R.string.subscriptions_keep_detail, !peer.strict) {
                save(peer.configure(mode, strictMirror = !it))
            }
        }
        if (!SubscriptionSync.isEnabled(app)) {
            row(R.string.subscription_sync_enable) { edit { SubscriptionSync.enable(app) } }
        } else if (mode != SubscriptionSharing.PAUSED) {
            if (preview != null) {
                val counts = getString(R.string.subscriptions_counts, preview.added, preview.removed, preview.kept)
                row(R.string.subscriptions_preview, counts) {
                    dialog = AlertDialog.Builder(requireContext()).setTitle(mode.label()).setMessage(counts)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.subscriptions_apply) { _, _ ->
                            edit { SubscriptionSync.approve(app, peer, preview) }
                        }.show()
                }
            }
            if (!peer.once) toggle(R.string.sync_auto, R.string.subscriptions_auto_detail, peer.automatic) {
                save(peer.copy(automatic = it))
            }
            val available = SubscriptionForeground.available(id)
            row(R.string.subscription_sync_now, if (available) null else getString(R.string.subscriptions_waiting)) {
                SubscriptionForeground.syncNow(id)
            }.isEnabled = available
        }
        if (!peer.strict && hidden.isNotEmpty()) {
            row(R.string.subscriptions_hidden, getString(R.string.subscriptions_show)) {
                dialog = AlertDialog.Builder(requireContext()).setTitle(R.string.subscriptions_show)
                    .setItems(hidden.map { it.name.ifBlank { it.url } }.toTypedArray()) { _, i ->
                        val channel = hidden[i]
                        edit { NewPipeDatabase.getInstance(app).subscriptionDAO().show(channel.serviceId, channel.url) }
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }
        }
        message?.let { row(R.string.subscription_sync_status, it) }
    }

    companion object {
        private const val DEVICE = "device"
        fun create(id: String) = DeviceSubscriptionsFragment().apply {
            arguments = Bundle().apply { putString(DEVICE, id) }
        }
    }
}
