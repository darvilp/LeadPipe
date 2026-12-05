package org.schabi.newpipe.fragments

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import com.google.android.material.chip.Chip
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FragmentMusicBinding
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.ServiceHelper

class MusicFragment : Fragment(R.layout.fragment_music) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentMusicBinding.bind(view)
        val context = requireContext()
        val searchFilters = binding.musicSearchFilters
        val touchTarget = DeviceUtils.dpToPx(48, context)
        for (filter in MusicMode.filters) {
            val chip = layoutInflater.inflate(R.layout.chip, searchFilters, false) as Chip
            chip.text = ServiceHelper.getTranslatedFilterString(filter, context)
            chip.setEnsureMinTouchTargetSize(true)
            chip.ensureAccessibleTouchTarget(touchTarget)
            chip.setOnClickListener {
                NavigationHelper.openMusicSearchFragment(
                    requireActivity().supportFragmentManager, filter,
                )
            }
            searchFilters.addView(chip)
        }
        binding.musicQueue.setOnClickListener { MusicMode.openQueue(requireContext()) }
        binding.musicAutoQueue.isChecked = MusicMode.autoQueueEnabled(requireContext())
        binding.musicAutoQueue.setOnCheckedChangeListener { _, enabled ->
            MusicMode.setAutoQueueEnabled(requireContext(), enabled)
        }
    }
}
