package org.schabi.newpipe.cast

import android.content.Intent
import android.widget.ArrayAdapter
import androidx.core.content.edit
import androidx.core.view.doOnDetach
import androidx.fragment.app.Fragment
import androidx.lifecycle.Observer
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.TvPairingHeaderBinding
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.views.TvActionPanel

/** Display the existing receiver PIN only while the pairing screen is open. */
object TvPairingDialog {
    @JvmStatic
    fun show(fragment: Fragment) {
        val context = fragment.requireContext()
        val header = TvPairingHeaderBinding.inflate(fragment.layoutInflater)
        val code = CastReceiver.pairingCode()
        val labels = if (code == null) {
            header.pairSteps.setText(R.string.tv_pair_disabled)
            // Default to Cancel when the viewer opted out of receiving casts.
            listOf(android.R.string.cancel, R.string.tv_enable_casting, R.string.subscription_sync_title)
        } else {
            header.pairSteps.text = context.getString(R.string.tv_pair_steps,
                CastReceiver.deviceName(), context.getString(R.string.title_activity_play_queue),
                context.getString(R.string.cast_remote_menu))
            val initial = code.value
            val observer = Observer<String?> { current ->
                if (current == null || current != initial) {
                    header.pairTitle.setText(R.string.tv_pair_phone)
                    header.pairSteps.setText(if (current == null) R.string.cast_locked
                        else R.string.tv_pair_done)
                } else {
                    header.pairTitle.text = context.getString(R.string.tv_pair_code, current)
                }
            }
            code.observe(fragment.viewLifecycleOwner, observer)
            header.root.doOnDetach { code.removeObserver(observer) }
            listOf(R.string.close, R.string.subscription_sync_title)
        }
        val rows = ArrayAdapter(context, R.layout.queue_action_dialog_row, labels.map(context::getString))
        TvActionPanel.show(fragment, header.root, rows) { index ->
            if (labels[index] == R.string.subscription_sync_title) {
                fragment.startActivity(Intent(context, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.EXTRA_SUBSCRIPTION_SYNC, true))
            } else if (labels[index] == R.string.tv_enable_casting) {
                PreferenceManager.getDefaultSharedPreferences(context).edit {
                    putBoolean(context.getString(R.string.cast_receiver_enabled_key), true)
                }
                CastReceiver.setEnabled(context, true)
                show(fragment)
            }
        }
    }
}
