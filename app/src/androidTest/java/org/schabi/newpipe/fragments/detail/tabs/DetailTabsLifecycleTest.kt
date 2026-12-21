package org.schabi.newpipe.fragments.detail.tabs

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayout
import io.reactivex.rxjava3.plugins.RxJavaPlugins
import io.reactivex.rxjava3.schedulers.TestScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockAction
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockCategory
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockSegment
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.fragments.detail.DescriptionFragment
import org.schabi.newpipe.fragments.list.sponsorblock.SponsorBlockFragment
import org.schabi.newpipe.fragments.list.videos.RelatedItemsFragment

@RunWith(AndroidJUnit4::class)
class DetailTabsLifecycleTest {
    @Test
    fun resumeRepairsDescriptionWithoutReplacingTheEditor() =
        checkRestoredPages(DetailTab.DESCRIPTION)

    @Test
    fun leavingFullscreenRepairsSponsorBlockWithoutReplacingDescription() =
        checkRestoredPages(DetailTab.SPONSOR_BLOCK)

    // Attach the same fragments FragmentManager would restore, with one missing the
    // separately cached StreamInfo. Leave the device's actual StateSaver files untouched.
    private fun checkRestoredPages(missing: DetailTab) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
                val tabsKey = activity.getString(R.string.video_tabs_key)
                val enabledKey = activity.getString(R.string.sponsor_block_enable_key)
                val previousTabs = prefs.getStringSet(tabsKey, null)
                val previousEnabled = prefs.all[enabledKey] as Boolean?
                prefs.edit().putStringSet(tabsKey, setOf("description", "sponsorblock"))
                    .putBoolean(enabledKey, true).apply()
                val parent = Fragment(R.layout.fragment_empty)
                val manager = activity.supportFragmentManager
                manager.beginTransaction().add(android.R.id.content, parent).commitNow()
                val info = StreamInfo(ServiceList.YouTube.serviceId, "video",
                    "https://example.invalid/video", "Video").apply {
                    streamType = StreamType.VIDEO_STREAM
                    addSponsorBlockSegment(SponsorBlockSegment("id", 500.0, 1500.0,
                        SponsorBlockCategory.SPONSOR, SponsorBlockAction.SKIP, serviceId))
                }
                val state = DetailTabsState().apply { preferredTag = missing.tag }
                val pager = ViewPager2(activity)
                val controller = DetailTabsController(
                    parent, pager, TabLayout(activity), null, state, TestHost(info))
                try {
                    controller.showInfo(info)
                    val adapter = pager.adapter as DetailTabsAdapter
                    val before = state.tabs.associate { it.tab to it.itemId }
                    val transaction = parent.childFragmentManager.beginTransaction()
                    for (spec in state.tabs) {
                        val restored = when {
                            spec.tab != missing -> spec.create()
                            missing == DetailTab.DESCRIPTION -> DescriptionFragment()
                            else -> SponsorBlockFragment()
                        }
                        transaction.add(restored, "f${spec.itemId}")
                    }
                    transaction.commitNow()

                    if (missing == DetailTab.DESCRIPTION) {
                        controller.onResume()
                    } else {
                        controller.onFullscreenChanged(false)
                    }

                    val after = state.tabs.associate { it.tab to it.itemId }
                    assertNotEquals(before.getValue(missing), after.getValue(missing))
                    assertEquals(before - missing, after - missing)
                    assertEquals(missing, adapter.specs[pager.currentItem].tab)
                    val replacement = adapter.createFragment(adapter.positionOf(missing))
                    parent.childFragmentManager.beginTransaction()
                        .add(replacement, "f${after.getValue(missing)}").commitNow()
                    val description = adapter.fragmentOf(DetailTab.DESCRIPTION) as DescriptionFragment
                    assertTrue(description.isForVideo(info.serviceId, info.url))
                    assertEquals(View.GONE, description.requireView()
                        .findViewById<View>(R.id.detail_staffs_bar_header_view).visibility)
                    val editor = requireNotNull(controller.sponsorBlockFragment())
                    assertTrue(editor.isForVideo(info.serviceId, info.url))
                    val segments = editor.requireView().findViewById<RecyclerView>(R.id.segment_list)
                    assertEquals(1, segments.adapter?.itemCount)
                    controller.onResume()
                    assertEquals(after, state.tabs.associate { it.tab to it.itemId })
                } finally {
                    controller.release()
                    manager.beginTransaction().remove(parent).commitNow()
                    prefs.edit().putStringSet(tabsKey, previousTabs).apply {
                        if (previousEnabled == null) remove(enabledKey)
                        else putBoolean(enabledKey, previousEnabled)
                    }.apply()
                }
            }
        }
    }

    @Test
    fun musicNextTabRestoresWithoutStateSaverObjects() {
        // This test only needs a fragment host. A launcher intent would restore a saved
        // queue and leave its service running after the activity closes.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val host = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<MainActivity>(host).use { scenario ->
            scenario.onActivity { activity ->
                val manager = activity.supportFragmentManager
                val info = StreamInfo(ServiceList.YouTube.serviceId, "aaaaaaaaaaa",
                    "https://www.youtube.com/watch?v=aaaaaaaaaaa", "Song")
                val original = RelatedItemsFragment.getInstance(info, "Cartoons")
                val originalArgs = Bundle(original.requireArguments())
                val previous = RxJavaPlugins.getIoSchedulerHandler()
                val scheduler = TestScheduler()
                RxJavaPlugins.setIoSchedulerHandler { scheduler }
                try {
                    original.setUseDefaultStateSaving(false)
                    manager.beginTransaction().add(android.R.id.content, original).commitNow()
                    val saved = manager.saveFragmentInstanceState(original)
                    manager.beginTransaction().remove(original).commitNow()

                    // Cover old installs with only the artist in arguments, and a new
                    // fragment recreated from just its arguments.
                    val legacy = RelatedItemsFragment().apply {
                        arguments = Bundle().apply { putString("music_artist", "Cartoons") }
                        setInitialSavedState(saved)
                    }
                    val fresh = RelatedItemsFragment().apply {
                        arguments = originalArgs
                    }
                    for (tab in listOf(legacy, fresh)) {
                        manager.beginTransaction().add(android.R.id.content, tab).commitNow()
                        assertEquals(info.url, tab.url)
                        assertEquals(info.serviceId, tab.serviceId)
                        val list = tab.requireView().findViewById<RecyclerView>(R.id.items_list)
                        val adapter = requireNotNull(list.adapter)
                        val header = adapter.createViewHolder(list, adapter.getItemViewType(0))
                        val toggle = header.itemView.findViewById<CompoundButton>(R.id.autoplay_switch)
                        assertEquals(activity.getString(R.string.music_auto_queue), toggle.text.toString())
                        manager.beginTransaction().remove(tab).commitNow()
                    }
                } finally {
                    RxJavaPlugins.setIoSchedulerHandler(previous)
                }
            }
        }
    }

    @Test
    fun retainedSponsorBlockTabUsesTheCurrentHost() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val preferences = PreferenceManager.getDefaultSharedPreferences(activity)
                val tabsKey = activity.getString(R.string.video_tabs_key)
                val enabledKey = activity.getString(R.string.sponsor_block_enable_key)
                val skippingKey = activity.getString(R.string.sponsor_block_skipping_enabled_key)
                val oldTabs = preferences.getStringSet(tabsKey, null)
                val oldEnabled = preferences.all[enabledKey] as Boolean?
                val oldSkipping = preferences.all[skippingKey] as Boolean?
                preferences.edit().putStringSet(tabsKey, setOf(DetailTab.SPONSOR_BLOCK.prefValue!!))
                    .putBoolean(enabledKey, true).putBoolean(skippingKey, true).apply()

                try {
                    val state = DetailTabsState()
                    val info = StreamInfo(ServiceList.YouTube.serviceId, "fixture",
                        "https://example.invalid/video", "Fixture")
                    val oldHost = TestHost(info)
                    val original = Fragment(R.layout.fragment_empty)
                    val manager = activity.supportFragmentManager
                    manager.beginTransaction().add(android.R.id.content, original).commitNow()
                    val oldPager = ViewPager2(activity)
                    val oldController = DetailTabsController(
                        original, oldPager, TabLayout(activity), null, state, oldHost)
                    val itemId = try {
                        oldController.showInfo(info)
                        state.tabs.single().itemId
                    } finally {
                        oldController.release()
                        manager.beginTransaction().remove(original).commitNow()
                    }
                    assertNull(original.context)

                    val current = Fragment(R.layout.fragment_empty)
                    manager.beginTransaction().add(android.R.id.content, current).commitNow()
                    val pager = ViewPager2(activity)
                    val currentHost = TestHost(info)
                    val controller = DetailTabsController(
                        current, pager, TabLayout(activity), null, state, currentHost)
                    try {
                        val adapter = pager.adapter as DetailTabsAdapter
                        val position = adapter.positionOf(DetailTab.SPONSOR_BLOCK)
                        assertTrue(position >= 0)
                        assertEquals(itemId, adapter.getItemId(position))
                        val editor = adapter.createFragment(position) as SponsorBlockFragment
                        assertEquals(0, oldHost.listenerRequests)
                        current.childFragmentManager.beginTransaction()
                            .add(editor, "sponsorblock-test").commitNow()
                        assertEquals(1, currentHost.listenerRequests)
                        assertTrue(editor.requireView()
                            .findViewById<CompoundButton>(R.id.skipping_is_enabled_switch).isChecked)
                    } finally {
                        controller.release()
                        manager.beginTransaction().remove(current).commitNow()
                    }
                } finally {
                    preferences.edit().putStringSet(tabsKey, oldTabs).apply {
                        if (oldEnabled == null) remove(enabledKey) else putBoolean(enabledKey, oldEnabled)
                        if (oldSkipping == null) remove(skippingKey) else putBoolean(skippingKey, oldSkipping)
                    }.apply()
                }
            }
        }
    }

    @Test
    fun fullscreenKeepsRebuiltPagesHiddenAndPreservesErrorStateOnExit() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = Fragment(R.layout.fragment_empty)
                val manager = activity.supportFragmentManager
                manager.beginTransaction().add(android.R.id.content, fragment).commitNow()
                val info = StreamInfo(ServiceList.YouTube.serviceId, "fixture",
                    "https://example.invalid/video", "Fixture")
                val host = TestHost(info)
                val pager = ViewPager2(activity)
                val tabs = TabLayout(activity)
                val controller = DetailTabsController(
                    fragment, pager, tabs, null, DetailTabsState(), host)
                try {
                    controller.showInfo(info)
                    assertEquals(View.VISIBLE, pager.visibility)
                    host.isFullscreen = true
                    controller.onFullscreenChanged(true)
                    assertEquals(View.GONE, pager.visibility)
                    controller.showLoading()
                    controller.showInfo(info)
                    controller.onViewStateRestored()
                    assertEquals(View.GONE, pager.visibility)
                    assertEquals(View.GONE, tabs.visibility)
                    host.isFullscreen = false
                    controller.onFullscreenChanged(false)
                    assertEquals(View.VISIBLE, pager.visibility)
                    controller.showError()
                    controller.onFullscreenChanged(false)
                    assertEquals(View.GONE, pager.visibility)
                } finally {
                    controller.release()
                    manager.beginTransaction().remove(fragment).commitNow()
                }
            }
        }
    }

    @Test
    fun switchingQueueModeReplacesOnlyTheNextTab() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
                val tabsKey = activity.getString(R.string.video_tabs_key)
                val previous = prefs.getStringSet(tabsKey, null)
                prefs.edit().putStringSet(tabsKey, setOf("related", "description")).apply()
                val fragment = Fragment(R.layout.fragment_empty)
                val manager = activity.supportFragmentManager
                manager.beginTransaction().add(android.R.id.content, fragment).commitNow()
                val state = DetailTabsState()
                val info = StreamInfo(ServiceList.YouTube.serviceId, "fixture",
                    "https://example.invalid/video", "Fixture").apply {
                    setSupportRelatedItems(true)
                }
                val host = TestHost(info)
                val controller = DetailTabsController(
                    fragment, ViewPager2(activity), TabLayout(activity), null, state, host)
                try {
                    controller.showInfo(info)
                    val before = state.tabs.associate { it.tab to it.itemId }
                    host.artist = "Artist"
                    controller.updateRelatedMusicMode()
                    val music = state.tabs.associate { it.tab to it.itemId }
                    assertEquals("Artist", state.relatedMusicArtist)
                    assertNotEquals(before[DetailTab.RELATED], music[DetailTab.RELATED])
                    assertEquals(before[DetailTab.DESCRIPTION], music[DetailTab.DESCRIPTION])

                    host.artist = null
                    controller.updateRelatedMusicMode()
                    assertNull(state.relatedMusicArtist)
                    assertEquals(music[DetailTab.DESCRIPTION],
                        state.tabs.single { it.tab == DetailTab.DESCRIPTION }.itemId)
                } finally {
                    controller.release()
                    manager.beginTransaction().remove(fragment).commitNow()
                    prefs.edit().putStringSet(tabsKey, previous).apply()
                }
            }
        }
    }

    private class TestHost(override val currentInfo: StreamInfo) :
        DetailTabsController.Host {
        override val serviceId get() = currentInfo.serviceId
        override var isFullscreen = false
        var artist: String? = null
        override fun relatedMusicArtist(info: StreamInfo) = artist
        var listenerRequests = 0
            private set

        override fun configureSponsorBlockEditor(editor: SponsorBlockFragment) {
            listenerRequests++
        }
    }
}
