package org.schabi.newpipe.fragments.list.search

import android.content.Context
import android.widget.PopupMenu
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager.widget.ViewPager
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.fragments.MainFragment
import org.schabi.newpipe.fragments.MusicFragment
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsManager
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.ServiceHelper

@RunWith(AndroidJUnit4::class)
class MusicTabSearchTest {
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
