package org.schabi.newpipe.local

import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity
import org.schabi.newpipe.info_list.ItemViewMode
import org.schabi.newpipe.local.LocalItemListAdapter.PlaylistFilter
import org.schabi.newpipe.local.bookmark.BookmarkFragment
import org.schabi.newpipe.player.music.MusicPlaylists

@RunWith(AndroidJUnit4::class)
class PlaylistModeTest {
    @Test
    fun draggingFilteredPlaylistsMovesOnlyVisibleSlotsInTheSavedOrder() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = object : ContextThemeWrapper(instrumentation.targetContext, R.style.LightTheme) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences("playlist-order-test", mode)
        }
        val a = PlaylistMetadataEntry(1, "One", "", 0, 2)
        val b = PlaylistRemoteEntity(0, "Two", "https://example.org/list", "", "Artist", 2L)
            .apply { uid = a.uid }
        val c = PlaylistMetadataEntry(3, "Three", "", 0, 2)
        val x = PlaylistMetadataEntry(4, "Four", "", 0, 2)
        val y = PlaylistMetadataEntry(5, "Five", "", 0, 2)
        instrumentation.runOnMainSync {
            MusicPlaylists.save(context, listOf(a, b, c))
            try {
                val adapter = LocalItemListAdapter(context).apply {
                    setUseItemHandle(true)
                    setHeader(View(context))
                    setPlaylistFilter(PlaylistFilter.MUSIC)
                    addItems(listOf(a, x, b, y, c))
                }
                val moves = mutableListOf<Pair<Int, Int>>()
                adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                    override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) {
                        assertEquals(1, itemCount)
                        moves.add(fromPosition to toPosition)
                    }
                })
                assertFalse(adapter.swapItems(0, 1)) // header
                assertFalse(adapter.swapItems(1, 4)) // beyond the filtered rows
                assertTrue(adapter.swapItems(1, 3))
                assertEquals(listOf(b, c, a), adapter.currentItemsList)
                assertEquals(listOf(b, x, c, y, a), adapter.itemsList)
                assertTrue(adapter.swapItems(3, 2))
                adapter.setPlaylistFilter(PlaylistFilter.VIDEO)
                assertEquals(listOf(x, y), adapter.currentItemsList)
                assertTrue(adapter.swapItems(2, 1))
                adapter.refreshPlaylistModes()
                assertEquals(listOf(y, x), adapter.currentItemsList)
                adapter.setPlaylistFilter(PlaylistFilter.ALL)
                assertEquals(listOf(b, y, a, x, c), adapter.currentItemsList)
                assertEquals(listOf(1 to 3, 3 to 2, 2 to 1), moves)
            } finally {
                MusicPlaylists.save(context, emptyList())
            }
        }
    }

    @Test
    fun detachedBookmarksIgnorePendingPreferenceChanges() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = PreferenceManager.getDefaultSharedPreferences(instrumentation.targetContext)
        instrumentation.runOnMainSync {
            // Deliver the callback without a host, as when Android posts it before onDetach.
            val bookmarks = BookmarkFragment()
            assertFalse(bookmarks.isAdded)
            bookmarks.onSharedPreferenceChanged(prefs, MusicPlaylists.PINS_KEY)
        }
    }

    @Test
    fun thumbnailSwitchAndNameFilterKeepTheFullPlaylistOrder() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = object : ContextThemeWrapper(instrumentation.targetContext, R.style.LightTheme) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                baseContext.getSharedPreferences("playlist-mode-test", mode)
        }
        val local = PlaylistMetadataEntry(7, "Road", "", 0, 2)
        val remote = PlaylistRemoteEntity(
            0, "Izintandokazi", "https://www.youtube.com/playlist?list=FLfixture123", "", "Artist", 3L,
        ).apply { uid = local.uid }
        val lists = listOf(local, remote)
        instrumentation.runOnMainSync {
            MusicPlaylists.save(context, listOf(remote))
            try {
                val parent = FrameLayout(context)
                val adapter = LocalItemListAdapter(context).apply {
                    setUseItemHandle(true)
                    setQuickEnqueueEnabled(true)
                    setPlaylistFilter(PlaylistFilter.VIDEO)
                    setWatchedCounts(mapOf(local.uid to 1))
                    addItems(lists)
                }
                fun firstButton(): TextView {
                    val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(0))
                    adapter.onBindViewHolder(holder, 0)
                    return holder.itemView.findViewById(R.id.itemStreamCountView)
                }

                assertEquals(listOf(local), adapter.currentItemsList)
                assertEquals(context.getString(R.string.playlist_progress_fraction, 1, 2), firstButton().text)
                assertTrue(firstButton().performClick())
                adapter.refreshPlaylistModes()
                assertEquals(0, adapter.itemCount)
                assertEquals(lists, adapter.itemsList)
                adapter.setPlaylistFilter(PlaylistFilter.MUSIC)
                assertEquals(lists, adapter.currentItemsList)
                assertFalse(firstButton().text.contains("/"))
                adapter.filter("FAV")
                assertEquals(listOf(remote), adapter.currentItemsList)
                assertTrue(firstButton().contentDescription.contains("Favorites"))
                adapter.setItemViewMode(ItemViewMode.GRID)
                adapter.setQuickEnqueueEnabled(false)
                assertFalse(firstButton().isClickable)
                adapter.setQuickEnqueueEnabled(true)
                assertTrue(firstButton().performClick())
                adapter.refreshPlaylistModes()
                assertEquals(0, adapter.itemCount)
                adapter.clearFilter()
                assertEquals(listOf(local), adapter.currentItemsList)
                adapter.setPlaylistFilter(PlaylistFilter.ALL)
                assertEquals(lists, adapter.currentItemsList)
            } finally {
                MusicPlaylists.save(context, emptyList())
            }
        }
    }
}
