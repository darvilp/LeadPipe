package org.schabi.newpipe.fragments

import android.view.inspector.WindowInspector
import android.widget.Button
import android.widget.ListView
import androidx.core.view.allViews
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.database.artist.Artist
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.settings.SettingsActivity

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class ArtistActionsTest {
    private val artist = Artist(0, "UC0000000000000000000000", "Moondog")
    private val prefs = PreferenceManager.getDefaultSharedPreferences(
        InstrumentationRegistry.getInstrumentation().targetContext
    )

    private fun picker() = WindowInspector.getGlobalWindowViews().asSequence()
        .flatMap { it.allViews }.filterIsInstance<ListView>()
        .single { it.choiceMode == ListView.CHOICE_MODE_SINGLE }

    private fun ListView.confirm() = rootView.findViewById<Button>(android.R.id.button1)

    @Test fun playOffersTheSavedOrderAndChangingItWaitsForConfirmation() {
        val key = "artist_play_order"
        val previous = prefs.getString(key, null)
        try {
            prefs.edit().putString(key, "SONGS").apply()
            ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
                scenario.onActivity { host ->
                    val url = "https://www.youtube.com/channel/${artist.channel}"
                    val youtube = ServiceList.YouTube
                    val info = ChannelInfo(0, artist.channel, url, url, "Moondog - Topic",
                        youtube.channelLHFactory.fromUrl(url)).apply {
                        tabs = listOf(youtube.channelTabLHFactory.fromUrl("$url/releases"))
                    }
                    ArtistActions(host, info).choose(listOf(artist), group = false)
                }
                scenario.onActivity { host ->
                    val order = picker()
                    assertEquals(host.getString(R.string.artist_mix_songs),
                        order.getItemAtPosition(order.checkedItemPosition))
                    assertTrue(order.confirm().isShown && order.confirm().isEnabled)
                    assertEquals(host.getString(R.string.artist_play), order.confirm().text)
                    order.performItemClick(null, 0, order.getItemIdAtPosition(0))
                    assertEquals(0, order.checkedItemPosition)
                    assertTrue(order.isAttachedToWindow)
                    order.rootView.findViewById<Button>(android.R.id.button2).performClick()
                }
            }
            assertEquals("SONGS", prefs.getString(key, null))
        } finally {
            prefs.edit().putString(key, previous).apply()
        }
    }

    @Test fun enqueueNextAcceptsThePreselectedOrderAndWaitsForQuantityConfirmation() {
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                ArtistActions(host).choose(listOf(artist), group = true, next = true)
            }
            scenario.onActivity { host ->
                val order = picker()
                assertEquals(host.getString(R.string.artist_next_step), order.confirm().text)
                order.confirm().performClick()
            }
            scenario.onActivity { host ->
                val quantity = picker()
                assertEquals(3, quantity.count)
                assertEquals(host.getString(R.string.enqueue_next_stream), quantity.confirm().text)
                quantity.performItemClick(null, 1, quantity.getItemIdAtPosition(1))
                assertEquals(1, quantity.checkedItemPosition)
                assertTrue(quantity.isAttachedToWindow)
                quantity.rootView.findViewById<Button>(android.R.id.button2).performClick()
            }
        }
    }
}
