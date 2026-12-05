package org.schabi.newpipe.fragments

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FragmentMusicBinding
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.util.NavigationHelper

class MusicFragment : Fragment(R.layout.fragment_music) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentMusicBinding.bind(view)
        binding.searchMusic.setOnClickListener {
            NavigationHelper.openMusicSearchFragment(requireActivity().supportFragmentManager)
        }
        binding.musicQueue.setOnClickListener { MusicMode.openQueue(requireContext()) }
        binding.musicAutoQueue.isChecked = MusicMode.autoQueueEnabled(requireContext())
        binding.musicAutoQueue.setOnCheckedChangeListener { _, enabled ->
            MusicMode.setAutoQueueEnabled(requireContext(), enabled)
        }
    }
}
