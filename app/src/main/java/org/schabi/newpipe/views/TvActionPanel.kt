package org.schabi.newpipe.views

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ListAdapter
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.schabi.newpipe.databinding.TvActionPanelBinding
import java.util.function.IntConsumer

/** Keep remote input in the activity window. Some TVs drop keys after showing a modal window. */
object TvActionPanel {
    @JvmStatic
    fun show(fragment: Fragment, header: View, rows: ListAdapter, onClick: IntConsumer) {
        if (rows.count == 0 || fragment.view == null) return
        val activity = fragment.requireActivity()
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        val previous = activity.currentFocus
        val lifecycle = fragment.viewLifecycleOwner.lifecycle
        val binding = TvActionPanelBinding.inflate(activity.layoutInflater, content, false)
        val panel = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = dismiss()

            fun dismiss() {
                lifecycle.removeObserver(this)
                content.removeView(binding.root)
                if (previous?.isShown == true) previous.requestFocus()
            }
        }
        lifecycle.addObserver(panel)
        binding.root.setOnClickListener { panel.dismiss() }
        binding.root.isFocusable = false
        binding.tvHeader.addView(header)
        val actions = binding.tvActions
        repeat(rows.count) { i ->
            val row = rows.getView(i, null, actions)
            row.isFocusable = true
            row.setOnClickListener {
                panel.dismiss()
                onClick.accept(i)
            }
            row.setOnKeyListener { _, key, event ->
                // Keep focus in the menu, including at the first and last action.
                when (key) {
                    KeyEvent.KEYCODE_BACK -> {
                        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) panel.dismiss()
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        val step = if (key == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                        if (event.action == KeyEvent.ACTION_DOWN) {
                            actions.getChildAt(i + step)?.requestFocus()
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> Unit
                    else -> return@setOnKeyListener false
                }
                true
            }
            actions.addView(row)
        }
        content.addView(binding.root)
        actions.getChildAt(0)?.requestFocus()
    }
}
