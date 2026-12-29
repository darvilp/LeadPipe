package org.schabi.newpipe.local.feed

import android.os.SystemClock
import android.widget.Spinner
import android.widget.Button
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.MutableLiveData
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xwray.groupie.GroupieAdapter
import io.reactivex.rxjava3.disposables.Disposable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.dao.FeedOrder
import org.schabi.newpipe.database.stream.StreamWithState
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.item.StreamItem
import org.schabi.newpipe.local.feed.service.FeedLoadService
import java.net.UnknownHostException
import java.time.OffsetDateTime

@RunWith(AndroidJUnit4::class)
class FeedRefreshRenderingTest {
    @Test
    fun sortDialogRemembersTheFeedWithoutChangingAnotherGroup() = withFeed { scenario, fragment ->
        val model = field(fragment, "viewModel") as FeedViewModel
        val previous = model.display
        val other = FeedDisplay.read(fragment.requireContext(), 42)
        try {
            scenario.onActivity {
                val dialog = fragment.showDisplayOptions()
                dialog.findViewById<Spinner>(R.id.order)!!.setSelection(FeedOrder.OLDEST.ordinal)
                dialog.findViewById<Spinner>(R.id.limit)!!.setSelection(FeedDisplay.limits.indexOf(3))
                dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
            }
            scenario.onActivity { activity ->
                assertEquals(FeedDisplay(FeedOrder.OLDEST, 3), model.display)
                assertEquals(model.display, FeedDisplay.read(activity, -1))
                assertEquals(other, FeedDisplay.read(activity, 42))
                val reopened = fragment.showDisplayOptions()
                assertEquals(FeedOrder.OLDEST.ordinal, reopened.findViewById<Spinner>(R.id.order)!!.selectedItemPosition)
                assertEquals("3", reopened.findViewById<Spinner>(R.id.limit)!!.selectedItem)
                reopened.cancel()
            }
        } finally {
            scenario.onActivity { model.updateDisplay(previous) }
        }
    }

    @Test
    fun dnsFailureOffersRetryWithCachedRowsAndUnchangedTimestamp() = withFeed { scenario, fragment ->
        val cached = loaded(item(1, null)).copy(oldestUpdate = OffsetDateTime.now().minusHours(1))
        scenario.onActivity { fragment.handleResult(cached) }
        awaitRows(scenario, fragment, listOf(1L))

        val error = FeedLoadService.RequestException(1, "channel", UnknownHostException("example.invalid"))
        scenario.onActivity { fragment.handleResult(cached.copy(itemsErrors = listOf(error))) }
        awaitRetry(scenario, R.string.feed_connection_error)
        awaitRows(scenario, fragment, listOf(1L))
    }

    @Test
    fun feedErrorIsNotShownAgainAfterActivityRecreation() = withFeed { scenario, fragment ->
        val error = FeedLoadService.RequestException(
            1, "0:https://www.youtube.com/channel/test",
            ParsingException("INTERNAL\": Internal error encountered.")
        )
        val loaded = loaded(item(1, null)).copy(itemsErrors = listOf(error))
        lateinit var model: FeedViewModel
        scenario.onActivity {
            model = field(fragment, "viewModel") as FeedViewModel
            (model.stateLiveData as MutableLiveData<FeedState>).value = loaded
        }
        awaitRetry(scenario, R.string.feed_service_error)

        scenario.recreate()
        scenario.onActivity { activity ->
            val restored = activity.supportFragmentManager.findFragmentByTag("test-feed") as FeedFragment
            assertSame(model, field(restored, "viewModel"))
            assertSame(loaded, field(restored, "displayedContent"))
            assertNull("Rotation replayed the last refresh error", field(restored, "retrySnackbar"))
            // A new failure for the same channel should still offer Retry.
            (model.stateLiveData as MutableLiveData<FeedState>).value = loaded.copy(itemsErrors = listOf(error))
            assertNotNull(field(restored, "retrySnackbar"))
        }
    }

    @Test
    fun changedFilterSnapshotReplacesNonemptyRowsDuringProgress() = withFeed { scenario, fragment ->
        val cache = FeedRefreshStateCache()
        val played = item(1, 1000)
        val unplayed = item(2, null)
        scenario.onActivity {
            fragment.handleResult(cache.remember(loaded(played, unplayed), true))
        }
        awaitRows(scenario, fragment, listOf(1L, 2L))

        scenario.onActivity {
            cache.remember(loaded(unplayed), false)
            fragment.handleResult(cache.progress(1, 10, 0))
        }
        awaitRows(scenario, fragment, listOf(2L))

        scenario.onActivity { fragment.handleResult(cache.progress(2, 10, 0)) }
        awaitRows(scenario, fragment, listOf(2L))
    }

    @Test
    fun emptyFilteredSnapshotClearsRowsAndCanReturnToAllItems() = withFeed { scenario, fragment ->
        val cache = FeedRefreshStateCache()
        val played = item(1, 1000)
        scenario.onActivity { fragment.handleResult(cache.remember(loaded(played), true)) }
        awaitRows(scenario, fragment, listOf(1L))

        scenario.onActivity {
            cache.remember(loaded(), false)
            fragment.handleResult(cache.progress(1, 10, 0))
        }
        awaitRows(scenario, fragment, emptyList())

        scenario.onActivity {
            cache.remember(loaded(played), true)
            fragment.handleResult(cache.progress(2, 10, 0))
        }
        awaitRows(scenario, fragment, listOf(1L))
    }

    @Test
    fun errorAppliesTheCurrentFilterIncludingAnEmptyResult() = withFeed { scenario, fragment ->
        val cache = FeedRefreshStateCache()
        val played = item(1, 1000)
        val unplayed = item(2, null)
        scenario.onActivity { fragment.handleResult(cache.remember(loaded(played, unplayed), true)) }
        awaitRows(scenario, fragment, listOf(1L, 2L))

        scenario.onActivity {
            cache.remember(loaded(unplayed), false)
            fragment.handleResult(cache.error(IllegalStateException("Refresh fixture")))
        }
        awaitRows(scenario, fragment, listOf(2L))

        scenario.onActivity {
            cache.remember(loaded(), false)
            fragment.handleResult(cache.error(IllegalStateException("Empty refresh fixture")))
        }
        awaitRows(scenario, fragment, emptyList())
    }

    @Test
    fun correctedStartReordersTheLiveWithoutLosingNewUploadHighlights() = withFeed { scenario, fragment ->
        val now = OffsetDateTime.now()
        val previous = now.minusHours(1)
        val upload = StreamItem(item(1, null).streamWithState.copy(feedDate = now.minusMinutes(5)))
        val live = item(2, null).streamWithState.let {
            it.copy(stream = it.stream.copy(streamType = StreamType.LIVE_STREAM), feedDate = now)
        }
        scenario.onActivity { fragment.handleResult(loaded(upload).copy(oldestUpdate = previous)) }
        awaitRows(scenario, fragment, listOf(1L))
        scenario.onActivity {
            fragment.handleResult(loaded(StreamItem(live), upload).copy(oldestUpdate = now))
        }
        awaitRows(scenario, fragment, listOf(2L, 1L))
        scenario.onActivity {
            assertEquals(2, field(fragment, "lastNewItemsCount"))
            val corrected = StreamItem(live.copy(feedDate = now.minusMonths(1)))
            fragment.handleResult(loaded(upload, corrected).copy(oldestUpdate = now))
        }
        awaitRows(scenario, fragment, listOf(1L, 2L))
        scenario.onActivity {
            assertEquals(1, field(fragment, "lastNewItemsCount"))
            assertEquals(0, fragment.firstNewItemPosition())
            // Oldest first can put a fresh upload below an old live broadcast.
            val old = StreamItem(live.copy(feedDate = now.minusMonths(1)))
            fragment.handleResult(loaded(old, upload).copy(oldestUpdate = now))
        }
        awaitRows(scenario, fragment, listOf(2L, 1L))
        scenario.onActivity {
            assertEquals(1, field(fragment, "lastNewItemsCount"))
            assertEquals(1, fragment.firstNewItemPosition())
        }
    }

    @Test
    fun changedViewModeIsAppliedWhileTheRefreshSnapshotStaysTheSame() = withFeed { scenario, fragment ->
        val cache = FeedRefreshStateCache()
        lateinit var preferences: android.content.SharedPreferences
        lateinit var gridKey: String
        lateinit var cardKey: String
        var oldGrid: Boolean? = null
        var oldCard: Boolean? = null
        scenario.onActivity { activity ->
            preferences = PreferenceManager.getDefaultSharedPreferences(activity)
            gridKey = activity.getString(R.string.grid_layout_enabled_key)
            cardKey = activity.getString(R.string.card_mode_enabled_key)
            oldGrid = preferences.all[gridKey] as Boolean?
            oldCard = preferences.all[cardKey] as Boolean?
            preferences.edit().putBoolean(gridKey, true).putBoolean(cardKey, false).commit()
            fragment.handleResult(cache.remember(loaded(item(1, null)), true))
            val progress = cache.progress(1, 10, 0)
            val model = field(fragment, "viewModel") as FeedViewModel
            (model.stateLiveData as MutableLiveData<FeedState>).value = progress
            fragment.handleResult(progress)
        }
        try {
            awaitRows(scenario, fragment, listOf(1L))
            for ((grid, card, version) in listOf(
                Triple(false, false, StreamItem.ItemVersion.NORMAL),
                Triple(false, true, StreamItem.ItemVersion.CARD),
                Triple(true, false, StreamItem.ItemVersion.GRID)
            )) {
                scenario.moveToState(Lifecycle.State.CREATED)
                InstrumentationRegistry.getInstrumentation()
                    .runOnMainSync {
                        preferences.edit().putBoolean(gridKey, grid)
                            .putBoolean(cardKey, card).commit()
                    }
                scenario.moveToState(Lifecycle.State.RESUMED)
                scenario.onActivity {
                    val adapter = field(fragment, "groupAdapter") as GroupieAdapter
                    assertEquals("Visible rows must adopt the changed preference during refresh",
                        version, (adapter.getItem(0) as StreamItem).itemVersion)
                }
            }
        } finally {
            preferences.edit().apply {
                if (oldGrid == null) remove(gridKey) else putBoolean(gridKey, oldGrid!!)
                if (oldCard == null) remove(cardKey) else putBoolean(cardKey, oldCard!!)
            }.commit()
        }
    }

    private fun withFeed(check: (ActivityScenario<MainActivity>, FeedFragment) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val fragment = FeedFragment.newInstance()
            scenario.onActivity { activity ->
                activity.supportFragmentManager.apply {
                    beginTransaction().replace(R.id.fragment_holder, fragment, "test-feed")
                        .addToBackStack(null).commit()
                    executePendingTransactions()
                }
                val model = field(fragment, "viewModel") as FeedViewModel
                // Stop database emissions without clearing the model retained across rotation.
                val subscription = FeedViewModel::class.java.getDeclaredField("combineDisposable")
                    .apply { isAccessible = true }.get(model) as Disposable
                subscription.dispose()
            }
            check(scenario, fragment)
        }
    }

    private fun awaitRetry(scenario: ActivityScenario<MainActivity>, @StringRes message: Int) {
        val deadline = SystemClock.uptimeMillis() + 5000
        do {
            var visible = false
            scenario.onActivity { activity ->
                val action = activity.findViewById<Button>(com.google.android.material.R.id.snackbar_action)
                val text = activity.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
                visible = action?.isShown == true && action.text.toString() == activity.getString(R.string.retry) &&
                    text?.text?.toString() == activity.getString(message)
            }
            if (visible) return
            SystemClock.sleep(20)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Missing Retry action for feed message $message")
    }

    private fun awaitRows(
        scenario: ActivityScenario<MainActivity>,
        fragment: FeedFragment,
        expected: List<Long>
    ) {
        val deadline = SystemClock.uptimeMillis() + 5000
        var actual = emptyList<Long>()
        do {
            scenario.onActivity {
                val adapter = field(fragment, "groupAdapter") as GroupieAdapter
                actual = (0 until adapter.itemCount).map { position ->
                    (adapter.getItem(position) as StreamItem).streamWithState.stream.uid
                }
            }
            if (actual == expected) return
            SystemClock.sleep(20)
        } while (SystemClock.uptimeMillis() < deadline)
        assertEquals(expected, actual)
    }

    private fun field(fragment: FeedFragment, name: String): Any? =
        FeedFragment::class.java.getDeclaredField(name).apply { isAccessible = true }.get(fragment)

    private fun loaded(vararg items: StreamItem) = FeedState.LoadedState(
        items = items.toList(), notLoadedCount = 0
    )

    private fun item(id: Long, progress: Long?) = StreamItem(
        StreamWithState(
            StreamEntity(
                uid = id, serviceId = 0, url = "https://example.invalid/feed/$id",
                title = "Feed fixture $id", streamType = StreamType.VIDEO_STREAM,
                duration = 60, uploader = "Fixture"
            ),
            progress
        )
    )
}
