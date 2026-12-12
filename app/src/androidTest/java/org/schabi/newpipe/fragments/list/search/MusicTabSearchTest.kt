package org.schabi.newpipe.fragments.list.search

import android.content.Context
import android.view.View
import android.widget.EditText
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
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.fragments.MainFragment
import org.schabi.newpipe.fragments.MusicFragment
import org.schabi.newpipe.info_list.InfoListAdapter
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsManager
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.ServiceHelper

@RunWith(AndroidJUnit4::class)
class MusicTabSearchTest {
    @Test
    fun artistResultOpensSongsAndCanSwitchToAlbumsOrGoBack() {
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
                            "https://m.youtube.com/channel/UCI4nit0QEzlABKjeqszpyGw",
                            "Smile.dk",
                        ).apply { uploaderId = "UCI4nit0QEzlABKjeqszpyGw" }
                        adapter.setInfoItemList(listOf(artist))
                        val row = adapter.onCreateViewHolder(items, adapter.getItemViewType(0))
                        adapter.onBindViewHolder(row, 0)
                        assertTrue(row.itemView.performClick())
                        manager.executePendingTransactions()

                        val search = manager.findFragmentById(R.id.fragment_holder) as SearchFragment
                        assertTrue(search.requireArguments().getBoolean(MusicMode.ARG_ENABLED))
                        assertEquals(MusicMode.SONGS, search.selectedContentFilter.single().name)
                        val input = activity.findViewById<EditText>(R.id.toolbar_search_edit_text)
                        assertEquals(artist.name, input.text.toString())

                        val playSongs = search.requireView().findViewById<View>(R.id.artist_play_songs)
                        val channel = search.requireView().findViewById<View>(R.id.artist_channel)
                        assertEquals(View.VISIBLE, channel.visibility)
                        assertEquals(View.GONE, playSongs.visibility)
                        val handler = ServiceList.YouTube.searchQHFactory.fromQuery(
                            artist.name, listOf(MusicMode.filter(MusicMode.SONGS)), emptyList(),
                        )
                        val track = StreamInfoItem(
                            artist.serviceId, "https://music.youtube.com/watch?v=bbbbBBBBbbb",
                            "Song", StreamType.VIDEO_STREAM,
                        ).apply { uploaderId = artist.uploaderId }
                        val result = SearchInfo(artist.serviceId, handler, artist.name).apply {
                            metaInfo = emptyList()
                            relatedItems = listOf(track)
                        }
                        search.handleResult(result)
                        assertEquals(View.VISIBLE, playSongs.visibility)

                        search.onSearchFilterSelected(
                            SearchFilterDialog.YOUTUBE_MUSIC_SERVICE_ID,
                            MusicMode.filter(MUSIC_ALBUMS).identifier,
                            arrayListOf(),
                        )
                        assertEquals(MUSIC_ALBUMS, search.selectedContentFilter.single().name)
                        assertEquals(View.GONE, playSongs.visibility)
                        assertEquals(View.GONE, channel.visibility)
                        assertEquals(artist.name, input.text.toString())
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
