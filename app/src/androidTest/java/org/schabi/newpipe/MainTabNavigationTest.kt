package org.schabi.newpipe

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageButton
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager.widget.ViewPager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.fragments.MainFragment
import org.schabi.newpipe.player.music.MusicMode
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsManager
import org.schabi.newpipe.util.NavigationHelper

@RunWith(AndroidJUnit4::class)
class MainTabNavigationTest {
    @Test
    fun holdSkipsNestedSearchesAndRestoresTheOriginalPager() = withMusicTab { scenario ->
        lateinit var original: MainFragment
        scenario.onActivity { activity ->
            val manager = activity.supportFragmentManager
            original = manager.findFragmentById(R.id.fragment_holder) as MainFragment
            NavigationHelper.openMusicSearchFragment(manager, MusicMode.SONGS)
            NavigationHelper.openBookmarksFragment(manager)
            NavigationHelper.openSearchFragment(manager, ServiceList.YouTube.serviceId, "")
            manager.executePendingTransactions()
            assertEquals(4, manager.backStackEntryCount)
        }
        scenario.withNavigationButton(up = true) { activity, button ->
            val manager = activity.supportFragmentManager
            val player = manager.findFragmentById(R.id.fragment_player_holder)
            assertTrue(button.performLongClick())
            assertSame(original, manager.findFragmentById(R.id.fragment_holder))
            assertSame(player, manager.findFragmentById(R.id.fragment_player_holder))
        }
        scenario.assertBackAtMusicTab()
    }

    @Test
    fun tapStillReturnsToSearchAndHoldWorksAfterRecreation() = withMusicTab { scenario ->
        scenario.onActivity { activity ->
            val manager = activity.supportFragmentManager
            NavigationHelper.openMusicSearchFragment(manager, MusicMode.SONGS)
            manager.executePendingTransactions()
            NavigationHelper.openBookmarksFragment(manager)
            NavigationHelper.openStatisticFragment(manager)
            manager.executePendingTransactions()
        }
        scenario.withNavigationButton(up = true) { activity, button ->
            assertTrue(button.performClick())
            val manager = activity.supportFragmentManager
            assertEquals(2, manager.backStackEntryCount)
            assertEquals(NavigationHelper.SEARCH_FRAGMENT_TAG, manager.getBackStackEntryAt(1).name)
        }
        scenario.recreate()
        scenario.withNavigationButton(up = true) { _, button ->
            assertTrue(button.performLongClick())
        }
        scenario.assertBackAtMusicTab()
    }

    private fun ActivityScenario<MainActivity>.assertBackAtMusicTab() {
        withNavigationButton(up = false) { activity, button ->
            val manager = activity.supportFragmentManager
            assertEquals(1, manager.backStackEntryCount)
            val main = manager.findFragmentById(R.id.fragment_holder) as MainFragment
            assertEquals(1, main.requireView().findViewById<ViewPager>(R.id.pager).currentItem)
            assertFalse(activity.findViewById<View>(R.id.toolbar_search_container).isShown)
            assertFalse(button.isLongClickable)
        }
    }

    // AppCompat rebuilds the toolbar menu on a later frame after each fragment change.
    private fun ActivityScenario<MainActivity>.withNavigationButton(
        up: Boolean,
        check: (MainActivity, ImageButton) -> Unit,
    ) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        do {
            var ready = false
            onActivity { activity ->
                val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
                val button = toolbar.children.filterIsInstance<ImageButton>()
                    .firstOrNull { it.isShown && it.drawable === toolbar.navigationIcon }
                    ?: return@onActivity
                val hasShortcut = button.createAccessibilityNodeInfo().actionList.any {
                    it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK &&
                        it.label == activity.getString(R.string.return_to_main_tab)
                }
                if (hasShortcut == up) {
                    check(activity, button)
                    ready = true
                }
            }
            if (ready) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Toolbar did not switch to the expected navigation mode (up=$up)")
    }

    private fun withMusicTab(test: (ActivityScenario<MainActivity>) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val key = context.getString(R.string.saved_tabs_key)
        val previousTabs = preferences.getString(key, null)
        try {
            TabsManager.getManager(context).saveTabs(listOf(Tab.BlankTab(), Tab.MusicTab()))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val manager = activity.supportFragmentManager
                    manager.executePendingTransactions()
                    val main = manager.findFragmentById(R.id.fragment_holder) as MainFragment
                    main.requireView().findViewById<ViewPager>(R.id.pager).setCurrentItem(1, false)
                }
                test(scenario)
            }
        } finally {
            preferences.edit().putString(key, previousTabs).apply()
        }
    }
}
