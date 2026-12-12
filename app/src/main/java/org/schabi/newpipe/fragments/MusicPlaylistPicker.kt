package org.schabi.newpipe.fragments

import android.content.Context
import androidx.appcompat.app.AlertDialog
import org.schabi.newpipe.R
import org.schabi.newpipe.database.LocalItem
import org.schabi.newpipe.database.playlist.PlaylistLocalItem
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.player.music.MusicPlaylists

object MusicPlaylistPicker {
    @JvmStatic
    fun show(context: Context, items: List<LocalItem>) {
        val lists = items.filterIsInstance<PlaylistLocalItem>()
        val dialog = AlertDialog.Builder(context).setTitle(R.string.music_manage_pins)
        if (lists.isEmpty()) {
            dialog.setMessage(R.string.music_pins_no_playlists).setPositiveButton(R.string.ok, null).show()
            return
        }
        val pins = MusicPlaylists.read(context)
        val checked = BooleanArray(lists.size) { MusicPlaylists.key(lists[it]) in pins }
        val names = lists.map {
            val source = if (it is PlaylistRemoteEntity) {
                NewPipe.getNameOfService(it.serviceId)
            } else {
                context.getString(R.string.local)
            }
            context.getString(R.string.music_pin_label, it.orderingName, source)
        }.toTypedArray()
        dialog.setMultiChoiceItems(names, checked) { _, index, selected -> checked[index] = selected }
            .setPositiveButton(R.string.ok) { _, _ ->
                MusicPlaylists.save(context, lists.filterIndexed { index, _ -> checked[index] })
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
