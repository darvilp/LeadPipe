package org.schabi.newpipe.fragments

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import kotlinx.coroutines.launch
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.database.artist.Artist
import org.schabi.newpipe.database.artist.ArtistGroup
import org.schabi.newpipe.database.artist.ArtistLibrary
import org.schabi.newpipe.databinding.ArtistLibraryRowBinding
import org.schabi.newpipe.databinding.FragmentArtistLibraryBinding
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.player.playqueue.ArtistOrder
import org.schabi.newpipe.util.NavigationHelper

class ArtistLibraryFragment : Fragment(R.layout.fragment_artist_library) {
    companion object {
        fun open(manager: FragmentManager, group: Long = 0L) {
            val screen = ArtistLibraryFragment().apply { arguments = Bundle().apply { putLong("group", group) } }
            manager.beginTransaction().replace(R.id.fragment_holder, screen).addToBackStack(null).commit()
        }
    }

    private val subscriptions = CompositeDisposable()
    private val database by lazy { NewPipeDatabase.getInstance(requireContext()) }
    private val dao get() = database.artistDao()
    private val groupId get() = arguments?.getLong("group")?.takeIf { it > 0 }
    private lateinit var actions: ArtistActions
    private var dialog: AlertDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val binding = FragmentArtistLibraryBinding.bind(view)
        actions = ArtistActions(requireContext())
        val rows = Rows()
        binding.libraryList.adapter = rows
        subscriptions.add(dao.observe(groupId).observeOn(AndroidSchedulers.mainThread()).subscribe({ library ->
            val group = library.groups.firstOrNull { it.id == groupId }
            if (groupId != null && group == null) {
                val owner = viewLifecycleOwner
                owner.lifecycleScope.launch {
                    owner.lifecycle.withResumed { parentFragmentManager.popBackStack() }
                }
                return@subscribe
            }
            val artists = library.selection(groupId)
            val title = group?.name ?: getString(R.string.my_artists)
            binding.libraryTitle.text = title
            binding.libraryMenu.contentDescription = getString(R.string.artist_options, title)
            binding.libraryMenu.setOnClickListener {
                if (group != null) groupMenu(group, library)
                else menu(title, listOf(
                    R.string.artist_group_new to { nameGroup(null, library) },
                    R.string.artist_import to { importTopics(library) },
                ))
            }
            binding.libraryEmpty.isVisible = artists.isEmpty()
            binding.libraryEmpty.setText(if (group == null) R.string.artist_library_empty else R.string.artist_group_empty)
            binding.importArtists.isVisible = group == null && artists.isEmpty()
            binding.importArtists.setOnClickListener { importTopics(library) }
            binding.selectArtists.isEnabled = artists.isNotEmpty() || group != null
            binding.selectArtists.setText(if (group != null && artists.isEmpty()) R.string.artist_group_edit else R.string.artist_select)
            binding.selectArtists.setOnClickListener {
                if (group != null && artists.isEmpty()) edit(group, library)
                else select(R.string.artist_select, artists) { selection ->
                    if (selection.isNotEmpty()) menu(getString(R.string.artist_select), listOf(
                        R.string.artist_play to { actions.choose(selection, true) },
                        R.string.enqueue to { actions.choose(selection, true, false) },
                        R.string.enqueue_next_stream to { actions.choose(selection, true, true) },
                    ))
                }
            }
            rows.library = library
            rows.entries = buildList {
                if (artists.isNotEmpty()) add(Row(group?.name ?: getString(R.string.all_artists), artists))
                if (group == null) library.groups.forEach {
                    add(Row(it.name, library.selection(it.id), group = it))
                }
                artists.forEach { add(Row(it.name, listOf(it), artist = it)) }
            }
            rows.notifyDataSetChanged()
        }, { error() }))
    }

    private data class Row(val title: String, val artists: List<Artist>, val group: ArtistGroup? = null, val artist: Artist? = null)

    private inner class Rows : BaseAdapter() {
        lateinit var library: ArtistLibrary
        var entries: List<Row> = emptyList()
        override fun getCount() = entries.size
        override fun getItem(position: Int) = entries[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = getItem(position)
            val binding = convertView?.let(ArtistLibraryRowBinding::bind)
                ?: ArtistLibraryRowBinding.inflate(layoutInflater, parent, false)
            val group = row.group
            val artist = row.artist
            val multiple = artist == null
            binding.name.text = if (multiple) getString(R.string.artist_group_count, row.title, row.artists.size) else row.title
            binding.name.setCompoundDrawablesRelativeWithIntrinsicBounds(when {
                group?.pinned == true -> R.drawable.ic_music_note
                multiple -> R.drawable.ic_playlist_add_check
                else -> R.drawable.ic_person
            }, 0, 0, 0)
            binding.name.setOnClickListener {
                when {
                    group != null -> open(parentFragmentManager, group.id)
                    artist != null -> {
                        val url = ServiceList.YouTube.channelLHFactory.getUrl("channel/${artist.channel}")
                        NavigationHelper.openMusicArtist(parentFragmentManager,
                            ChannelInfoItem(artist.service, url, artist.name).apply { uploaderId = artist.channel })
                    }
                    else -> actions.choose(row.artists, true)
                }
            }
            binding.play.contentDescription = getString(R.string.artist_group_play, row.title)
            binding.enqueue.contentDescription = getString(R.string.artist_group_enqueue, row.title)
            binding.play.isEnabled = row.artists.isNotEmpty()
            binding.enqueue.isEnabled = row.artists.isNotEmpty()
            actions.bind(binding.play, binding.enqueue, row.artists, multiple)
            binding.mix.isVisible = multiple && row.artists.isNotEmpty()
            TooltipCompat.setTooltipText(binding.mix, getString(R.string.artist_radio_description))
            binding.mix.setOnClickListener { actions.play(row.artists, ArtistOrder.RADIO) }
            binding.options.isVisible = artist != null || group != null
            binding.options.contentDescription = getString(R.string.artist_options, row.title)
            binding.options.setOnClickListener {
                if (group != null) groupMenu(group, library)
                if (artist != null) artistMenu(artist, library)
            }
            return binding.root
        }
    }

    private fun artistMenu(artist: Artist, library: ArtistLibrary) {
        val group = library.groups.find { it.id == groupId }
        menu(artist.name, buildList {
            if (group != null) {
                val members = library.selection(group.id)
                val index = members.indexOf(artist)
                fun move(to: Int) {
                    val changed = members.toMutableList()
                    changed.add(to, changed.removeAt(index))
                    write { dao.setMembers(group, changed) }
                }
                if (index > 0) add(R.string.artist_move_up to { move(index - 1) })
                if (index < members.lastIndex) add(R.string.artist_move_down to { move(index + 1) })
            }
            add(R.string.artist_unfollow to {
                confirm(getString(R.string.artist_unfollow_confirm, artist.name)) { dao.unfollow(artist) }
            })
        })
    }

    private fun groupMenu(group: ArtistGroup, library: ArtistLibrary) {
        val pin = if (group.pinned) R.string.artist_group_unpin else R.string.artist_group_pin
        menu(group.name, listOf(
            R.string.artist_group_edit to { edit(group, library) },
            pin to { write { dao.update(group.copy(pinned = !group.pinned)) } },
            R.string.rename to { nameGroup(group, library) },
            R.string.delete to { confirm(getString(R.string.artist_group_delete, group.name)) { dao.remove(group) } },
        ))
    }

    private fun nameGroup(group: ArtistGroup?, library: ArtistLibrary) {
        val input = EditText(requireContext()).apply {
            setSingleLine()
            setText(group?.name.orEmpty())
            setHint(R.string.artist_group_name)
        }
        dialog = AlertDialog.Builder(requireContext()).setTitle(R.string.artist_group_name).setView(input)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    if (group == null) edit(ArtistGroup(name), library)
                    else write { dao.update(group.copy(name = name)) }
                }
            }.setNegativeButton(R.string.cancel, null).show()
    }

    private fun edit(group: ArtistGroup, library: ArtistLibrary) {
        val current = library.selection(group.id)
        select(R.string.artist_group_edit, library.artists, current.toSet()) { chosen ->
            val members = current.filter { it in chosen } + chosen.filterNot { it in current }
            write { dao.setMembers(group, members) }
        }
    }

    private fun importTopics(library: ArtistLibrary) {
        val saved = library.artists.mapTo(hashSetOf()) { it.channel }
        subscriptions.add(database.subscriptionDAO().listByService(ServiceList.YouTube.serviceId)
            .firstOrError().map { subscriptions ->
                subscriptions.mapNotNull { Artist.fromChannel(it.serviceId, it.url.orEmpty(), it.name.orEmpty(), true) }
                    .distinctBy { it.channel }.filterNot { it.channel in saved }
            }.observeOn(AndroidSchedulers.mainThread()).subscribe({ topics ->
                if (topics.isEmpty()) Toast.makeText(requireContext(), R.string.artist_import_empty, Toast.LENGTH_LONG).show()
                else select(R.string.artist_import, topics) { chosen -> write { dao.follow(chosen) } }
            }, { error() }))
    }

    private fun select(title: Int, list: List<Artist>, selected: Set<Artist> = emptySet(), done: (List<Artist>) -> Unit) {
        val checked = BooleanArray(list.size) { list[it] in selected }
        dialog = AlertDialog.Builder(requireContext()).setTitle(title)
            .setMultiChoiceItems(list.map { it.name }.toTypedArray(), checked) { _, i, yes -> checked[i] = yes }
            .setPositiveButton(R.string.ok) { _, _ -> done(list.filterIndexed { i, _ -> checked[i] }) }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun menu(title: String, choices: List<Pair<Int, () -> Unit>>) {
        dialog = AlertDialog.Builder(requireContext()).setTitle(title)
            .setItems(choices.map { getString(it.first) }.toTypedArray()) { _, index -> choices[index].second() }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun confirm(message: String, change: () -> Unit) {
        dialog = AlertDialog.Builder(requireContext()).setMessage(message)
            .setPositiveButton(R.string.ok) { _, _ -> write(change) }
            .setNegativeButton(R.string.cancel, null).show()
    }

    private fun write(change: () -> Unit) {
        subscriptions.add(Completable.fromAction(change).subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread()).subscribe({}, { error() }))
    }

    private fun error() = Toast.makeText(requireContext(), R.string.artist_library_error, Toast.LENGTH_LONG).show()

    override fun onDestroyView() {
        subscriptions.clear()
        dialog?.dismiss()
        dialog = null
        actions.cancel()
        super.onDestroyView()
    }
}
