package org.schabi.newpipe.local.playlist

import android.view.View
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.ListView
import androidx.core.view.allViews
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.LocalItemListAdapter
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.util.SortMode

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class PlaylistMovesTest {
    private fun dialogList() = WindowInspector.getGlobalWindowViews().asSequence()
        .flatMap { it.allViews }.filterIsInstance<ListView>().single()

    @Test fun placeAfterSecondMatchInReverseOrderAndUndoAcrossRowRefresh() {
        val original = listOf(1L, 2L, 3L, 4L, 2L, 5L).mapIndexed { index, id ->
            val uploader = if (id == 2L) "Copper" else "Other"
            val stream = StreamEntity(id, 0, "https://example.org/$id", "Track $id",
                StreamType.VIDEO_STREAM, 60, uploader)
            PlaylistStreamEntry(stream, 0, id, index)
        }
        lateinit var adapter: LocalItemListAdapter
        var edits = 0
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                val list = RecyclerView(host)
                host.setContentView(list)
                adapter = LocalItemListAdapter(host)
                adapter.sortMode = SortMode.ORIGIN_REVERSE
                adapter.addItems(original)
                adapter.filter("Track 3")
                PlaylistMoves(list, adapter) { edits++ }.show(listOf(original[5], original[2]))
            }
            scenario.onActivity { host ->
                val menu = dialogList()
                val after = (0 until menu.count).single {
                    menu.getItemAtPosition(it) == host.getString(R.string.playlist_move_after)
                }
                menu.performItemClick(null, after, after.toLong())
            }
            scenario.onActivity {
                val destinations = dialogList()
                val search = destinations.rootView.findViewById<EditText>(R.id.destination_search)
                assertEquals(4, destinations.count)
                search.setText("no matches")
                assertEquals(0, destinations.count)
                search.setText("cOPPer")
                assertEquals(2, destinations.count)
                destinations.performItemClick(null, 1, destinations.getItemIdAtPosition(1))
                val rows = adapter.itemsList.map { it as PlaylistStreamEntry }
                assertEquals(listOf(2L, 4L, 2L, 5L, 3L, 1L), rows.map { it.streamId })
                assertEquals(listOf(5, 4, 3, 2, 1, 0), rows.map { it.joinIndex })
                assertEquals(listOf(rows[4]), adapter.currentItemsList)
                assertEquals(1, edits)
                adapter.clearStreamItemList()
                adapter.addItems(rows.map { it.copy(progressMillis = 42) })
            }
            scenario.onActivity { host ->
                assertTrue(host.findViewById<View>(
                    com.google.android.material.R.id.snackbar_action).performClick())
                assertEquals(2, edits)
                assertEquals(original.reversed().map { it.copy(progressMillis = 42) },
                    adapter.itemsList)
            }
        }
    }
}
