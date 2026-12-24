package org.schabi.newpipe.fragments.list.search

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.PopupMenu
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager.widget.ViewPager
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import io.reactivex.rxjava3.plugins.RxJavaPlugins
import io.reactivex.rxjava3.schedulers.TestScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.fragments.MainFragment
import org.schabi.newpipe.fragments.MusicFragment
import org.schabi.newpipe.fragments.list.channel.ChannelFragment
import org.schabi.newpipe.info_list.InfoItemBuilder
import org.schabi.newpipe.info_list.InfoListAdapter
import org.schabi.newpipe.info_list.buildInfoItemState
import org.schabi.newpipe.info_list.holder.StreamInfoItemHolder
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsManager
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.ServiceHelper

@RunWith(AndroidJUnit4::class)
class MusicTabSearchTest {
    @Test
    fun quickEnqueueDestinationFollowsTheSearchScreenAndLeavesItsFiltersAlone() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val manager = activity.supportFragmentManager
                fun destination(music: Boolean): ImageButton {
                    manager.executePendingTransactions()
                    val button = activity.findViewById<ImageButton>(R.id.toolbar_search_queue)
                    val label = if (music) R.string.quick_enqueue_music_destination
                        else R.string.quick_enqueue_video_destination
                    assertEquals(android.view.View.VISIBLE, button.visibility)
                    assertTrue("The active search must own the toggle", button.hasOnClickListeners())
                    assertEquals(activity.getString(label), button.contentDescription)
                    return button
                }
                NavigationHelper.openSearchFragment(manager, ServiceList.YouTube.serviceId, "")
                assertTrue(destination(false).performClick())
                destination(true)
                val regular = manager.findFragmentById(R.id.fragment_holder) as SearchFragment
                assertFalse(regular.isMusicMode)

                NavigationHelper.openMusicSearchFragment(manager, MusicMode.SONGS)
                assertTrue(destination(true).performClick())
                destination(false)
                val music = manager.findFragmentById(R.id.fragment_holder) as SearchFragment
                assertTrue(music.isMusicMode)
                assertEquals(MusicMode.SONGS, music.selectedContentFilter.single().name)
                val input = activity.findViewById<EditText>(R.id.toolbar_search_edit_text)
                input.setText("nested search")
                assertTrue(activity.findViewById<android.view.View>(R.id.toolbar_search_clear).performClick())
                assertEquals("", input.text.toString())

                assertTrue(manager.popBackStackImmediate())
                assertTrue(destination(true).performClick())
                destination(false)
                assertTrue(destination(false).performClick())
                assertSame(regular, manager.findFragmentById(R.id.fragment_holder))
                assertTrue(manager.popBackStackImmediate())
                NavigationHelper.openSearchFragment(manager, ServiceList.YouTube.serviceId, "")
                destination(false)
            }
        }
    }

    @Test
    fun keyboardSearchStillSubmitsWhileQuickEnqueueTargetsMusic() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val manager = activity.supportFragmentManager
                NavigationHelper.openSearchFragment(manager, ServiceList.YouTube.serviceId, "")
                manager.executePendingTransactions()
                val search = manager.findFragmentById(R.id.fragment_holder) as SearchFragment
                val previousScheduler = RxJavaPlugins.getIoSchedulerHandler()
                val scheduler = TestScheduler()
                RxJavaPlugins.setIoSchedulerHandler { scheduler }
                try {
                    val input = activity.findViewById<EditText>(R.id.toolbar_search_edit_text)
                    val toggle = activity.findViewById<ImageButton>(R.id.toolbar_search_queue)
                    input.setText("test search")
                    assertTrue(toggle.performClick())
                    assertTrue(search.searchString.isNullOrEmpty())
                    input.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
                    assertEquals("test search", search.searchString)
                    assertFalse(search.isMusicMode)
                    assertEquals(activity.getString(R.string.quick_enqueue_music_destination),
                        toggle.contentDescription)
                } finally {
                    RxJavaPlugins.setIoSchedulerHandler(previousScheduler)
                }
            }
        }
    }

    @Test
    fun bothSearchLayoutsShowMusicPlaysAndClearRecycledCounts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val holder = StreamInfoItemHolder(InfoItemBuilder(activity), FrameLayout(activity))
                fun checkRow(item: StreamInfoItem, expected: String) {
                    holder.updateFromItem(item, null)
                    assertEquals(expected, holder.itemAdditionalDetails.text.toString())
                    assertEquals(expected, buildInfoItemState(activity, item, null)?.details.orEmpty())
                }
                val song = StreamInfoItem(
                    ServiceList.YouTube.serviceId, "https://music.youtube.com/watch?v=bbbbBBBBbbb",
                    "Song", StreamType.VIDEO_STREAM,
                )
                song.viewCount = 1L
                checkRow(song, activity.resources.getQuantityString(R.plurals.plays, 1,
                    Localization.shortCount(activity, 1)))
                song.viewCount = 0L
                checkRow(song, activity.getString(R.string.no_plays))
                song.viewCount = -1L
                checkRow(song, "")
                val video = StreamInfoItem(
                    ServiceList.YouTube.serviceId, "https://www.youtube.com/watch?v=bbbbBBBBbbb",
                    "Video", StreamType.VIDEO_STREAM,
                )
                video.viewCount = 42L
                checkRow(video, Localization.shortViewCount(activity, 42))
            }
        }
    }

    @Test
    fun artistResultOpensChannelDirectlyAndBackReturnsToArtists() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val experimentalKey = context.getString(R.string.use_experimental_new_ui_key)
        val previousExperimental = preferences.all[experimentalKey] as? Boolean
        preferences.edit().putBoolean(experimentalKey, false).apply()

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val previousScheduler = RxJavaPlugins.getIoSchedulerHandler()
                    val testScheduler = TestScheduler()
                    RxJavaPlugins.setIoSchedulerHandler { testScheduler }
                    try {
                        val manager = activity.supportFragmentManager
                        NavigationHelper.openMusicSearchFragment(manager, MUSIC_ARTISTS)
                        manager.executePendingTransactions()
                        val artists = manager.findFragmentById(R.id.fragment_holder) as SearchFragment
                        val items = artists.requireView().findViewById<RecyclerView>(R.id.items_list)
                        val adapter = items.adapter as InfoListAdapter
                        val artist = ChannelInfoItem(
                            ServiceList.YouTube.serviceId,
                            "https://m.youtube.com/channel/UCVUqQBZtiy34_iN0040XUkA",
                            "Cartoons",
                        ).apply { uploaderId = "UCVUqQBZtiy34_iN0040XUkA" }
                        adapter.setInfoItemList(listOf(artist))
                        val row = adapter.onCreateViewHolder(items, adapter.getItemViewType(0))
                        adapter.onBindViewHolder(row, 0)
                        assertTrue(row.itemView.performClick())
                        manager.executePendingTransactions()

                        val channel = manager.findFragmentById(R.id.fragment_holder) as ChannelFragment
                        assertTrue(channel.requireArguments().getBoolean(MusicMode.ARG_ENABLED))
                        assertTrue(manager.popBackStackImmediate())
                        assertSame(artists, manager.findFragmentById(R.id.fragment_holder))
                        assertEquals(MUSIC_ARTISTS, artists.selectedContentFilter.single().name)
                    } finally {
                        RxJavaPlugins.setIoSchedulerHandler(previousScheduler)
                    }
                }
            }
        } finally {
            val edit = preferences.edit()
            if (previousExperimental == null) edit.remove(experimentalKey)
            else edit.putBoolean(experimentalKey, previousExperimental)
            edit.apply()
        }
    }

    @Test
    fun shortcutsOpenSearchWithTheChosenMusicFilter() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val manager = activity.supportFragmentManager
                manager.executePendingTransactions()
                val music = MusicFragment()
                manager.beginTransaction().replace(R.id.fragment_holder, music).commitNow()

                MusicMode.filters.forEachIndexed { index, filter ->
                    val shortcuts = music.requireView().findViewById<ChipGroup>(
                        R.id.music_search_filters,
                    )
                    assertEquals(MusicMode.filters.size, shortcuts.childCount)
                    val shortcut = shortcuts.getChildAt(index) as Chip
                    assertEquals(
                        ServiceHelper.getTranslatedFilterString(filter, activity),
                        shortcut.text.toString(),
                    )
                    assertTrue(shortcut.performClick())
                    manager.executePendingTransactions()

                    val search = manager.findFragmentById(R.id.fragment_holder) as SearchFragment
                    assertTrue(search.requireArguments().getBoolean(MusicMode.ARG_ENABLED))
                    assertEquals(filter, search.selectedContentFilter.single().name)
                    assertTrue(manager.popBackStackImmediate())
                }
            }
        }
    }

    @Test
    fun toolbarSearchDefaultsToSongsOnTheMusicTab() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val tabsKey = context.getString(R.string.saved_tabs_key)
        val previousTabs = preferences.getString(tabsKey, null)
        TabsManager.getManager(context).saveTabs(listOf(Tab.BlankTab(), Tab.MusicTab()))

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val manager = activity.supportFragmentManager
                    NavigationHelper.openMainFragment(manager)
                    manager.executePendingTransactions()

                    fun openToolbarSearch(position: Int): SearchFragment {
                        val main = manager.findFragmentById(R.id.fragment_holder) as MainFragment
                        val pager = main.requireView().findViewById<ViewPager>(R.id.pager)
                        pager.setCurrentItem(position, false)
                        val menu = PopupMenu(activity, pager).menu
                        activity.menuInflater.inflate(R.menu.menu_main_fragment, menu)
                        assertTrue(main.onOptionsItemSelected(menu.findItem(R.id.action_search)))
                        manager.executePendingTransactions()
                        return manager.findFragmentById(R.id.fragment_holder) as SearchFragment
                    }

                    val musicSearch = openToolbarSearch(1)
                    assertTrue(musicSearch.requireArguments().getBoolean(MusicMode.ARG_ENABLED))
                    assertEquals(MusicMode.SONGS, musicSearch.selectedContentFilter.single().name)

                    assertTrue(manager.popBackStackImmediate())
                    val regularSearch = openToolbarSearch(0)
                    assertFalse(regularSearch.arguments?.getBoolean(MusicMode.ARG_ENABLED) == true)
                }
            }
        } finally {
            preferences.edit().putString(tabsKey, previousTabs).apply()
        }
    }
}
