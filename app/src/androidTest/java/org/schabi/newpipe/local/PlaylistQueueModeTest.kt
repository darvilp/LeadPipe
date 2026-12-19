package org.schabi.newpipe.local

import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.LocalPlaylistHeaderBinding
import org.schabi.newpipe.databinding.PlaylistControlBinding
import org.schabi.newpipe.databinding.PlaylistHeaderBinding
import org.schabi.newpipe.player.music.PlaylistQueueMode

@RunWith(AndroidJUnit4::class)
class PlaylistQueueModeTest {
    @Test
    fun countSwitchesBothHeadersWithoutLosingDurationOrChangingThePin() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.LightTheme)
            val inflater = LayoutInflater.from(context)
            val remote = PlaylistHeaderBinding.inflate(inflater)
            checkSwitch(remote.playlistStreamCount, remote.playlistControl, pinned = false)
            val local = LocalPlaylistHeaderBinding.inflate(inflater)
            checkSwitch(local.playlistStreamCount, local.playlistControl, pinned = true)
        }
    }

    private fun checkSwitch(count: TextView, controls: PlaylistControlBinding, pinned: Boolean) {
        val mode = PlaylistQueueMode().apply { this.pinned = pinned }
        fun render() {
            mode.bind(count, controls, mode.isMusic(), ::render)
        }
        fun checkMode(music: Boolean) {
            assertEquals(music, mode.isMusic())
            assertEquals(pinned, mode.pinned)
            assertNotNull(count.compoundDrawablesRelative[0])
            val action = if (music) R.string.playlist_use_video_queue else R.string.playlist_use_music_queue
            assertEquals(count.context.getString(action), ViewCompat.getStateDescription(count))
            val label = if (music) R.string.notification_action_shuffle else R.string.controls_background_title
            assertEquals(count.context.getString(label), controls.playlistCtrlPlayBgLabel.text.toString())
        }

        count.text = "12 videos · 41:30"
        render()
        checkMode(pinned)
        assertTrue(count.performClick())
        checkMode(!pinned)
        assertEquals("12 videos · 41:30", count.text.toString())
        render() // Refreshing the list or saving a reorder must preserve the choice.
        checkMode(!pinned)
        val state = Bundle().also(mode::save)
        val restored = PlaylistQueueMode().apply { restore(state) }
        assertEquals(!pinned, restored.isMusic(pinned))
        assertTrue(count.performClick())
        checkMode(pinned)
    }

    @Test
    fun openingFromMusicAndLateBookmarkLookupAreDefaultsOnly() {
        val mode = PlaylistQueueMode()
        assertFalse(mode.isMusic())
        assertTrue(mode.isMusic(openedInMusic = true))
        mode.pinned = true
        assertTrue(mode.isMusic())
    }
}
