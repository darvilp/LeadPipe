package org.schabi.newpipe.fragments

import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.google.android.material.chip.Chip
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.R
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.databinding.FragmentMusicBinding
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.player.music.MusicPlaylists
import org.schabi.newpipe.plugin.MissingPluginHelper
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.OnClickGesture
import org.schabi.newpipe.util.ServiceHelper

class MusicFragment : Fragment(R.layout.fragment_music) {
    private var playlists: Disposable? = null
    private var allMusic: AllMusicControls? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentMusicBinding.bind(view)
        allMusic = AllMusicControls(binding.allMusicControls)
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
        binding.myArtists.setOnClickListener { ArtistLibraryFragment.open(requireActivity().supportFragmentManager) }
        binding.musicQueue.setOnClickListener { MusicMode.openQueue(requireContext()) }
        binding.musicAutoQueue.isChecked = MusicMode.autoQueueEnabled(requireContext())
        binding.musicAutoQueue.setOnCheckedChangeListener { _, enabled ->
            MusicMode.setAutoQueueEnabled(requireContext(), enabled)
        }

        val adapter = LocalItemListAdapter(context)
        adapter.setQuickEnqueueEnabled(true)
        adapter.setPlaylistFilter(LocalItemListAdapter.PlaylistFilter.ALL)
        binding.musicPlaylists.adapter = adapter
        adapter.setSelectedListener(object : OnClickGesture<LocalItem>() {
            override fun selected(item: LocalItem) {
                val manager = requireActivity().supportFragmentManager
                when (item) {
                    is PlaylistMetadataEntry ->
                        NavigationHelper.openLocalPlaylistFragment(manager, item.uid, item.name)
                    is PlaylistRemoteEntity -> {
                        if (MissingPluginHelper.interceptIfMissing(requireActivity(), item.serviceId)) return
                        NavigationHelper.openMusicPlaylistFragment(manager, item.serviceId, item.url, item.orderingName)
                    }
                }
            }
        })
        playlists = MusicPlaylists.observe(context)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ lists ->
                binding.musicManagePins.isEnabled = true
                binding.musicManagePins.setOnClickListener { MusicPlaylistPicker.show(context, lists.all) }
                binding.musicPlaylists.isVisible = lists.pinned.isNotEmpty()
                allMusic?.showFor(lists.pinned)
                adapter.clearStreamItemList()
                adapter.addItems(lists.pinned)
            }, { Log.e("MusicFragment", "Cannot load music playlists", it) })
    }

    override fun onDestroyView() {
        playlists?.dispose()
        playlists = null
        allMusic?.cancel()
        allMusic = null
        super.onDestroyView()
    }
}
