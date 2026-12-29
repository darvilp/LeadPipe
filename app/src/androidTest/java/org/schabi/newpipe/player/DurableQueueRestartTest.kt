package org.schabi.newpipe.player

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.Player as PlaybackPlayer
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.navigation.NavigationView
import com.google.android.material.tabs.TabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.room.Room
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.local.feed.FeedDatabaseManager
import org.schabi.newpipe.player.mediabrowser.MediaBrowserImpl
import org.schabi.newpipe.player.mediabrowser.MediaBrowserPlaybackPreparer
import org.schabi.newpipe.player.mediabrowser.ID_SUBSCRIPTIONS
import java.time.OffsetDateTime
import org.schabi.newpipe.App
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FragmentVideoDetailBinding
import org.schabi.newpipe.extractor.InfoItem.InfoType
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.fragments.detail.DetailActions
import org.schabi.newpipe.fragments.detail.DetailHeaderBinder
import org.schabi.newpipe.info_list.QuickEnqueue
import org.schabi.newpipe.player.helper.AudioPlaybackDiagnostics
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.DurableQueueStore
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueFile
import org.schabi.newpipe.player.playqueue.QueueSnapshot
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.InfoCache
import org.schabi.newpipe.util.KEY_URL
import org.schabi.newpipe.util.MediaButtonReceiver
import org.schabi.newpipe.util.NavigationHelper
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Run seed, force-stop/reboot, then restore on an isolated emulator. */
@RunWith(AndroidJUnit4::class)
class DurableQueueRestartTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val first = "https://www.youtube.com/watch?v=aaaaaaaaaaa"
    private val second = "https://www.youtube.com/watch?v=bbbbbbbbbbb"
    private val snapshot = QueueSnapshot(
        listOf(item("other", second), item("duplicate", first), item("original", first)),
        "duplicate", 5000, RepeatMode.ALL.ordinal,
        listOf("original", "other", "duplicate"), null,
    )
    private val musicFile = QueueFile(File(context.noBackupFilesDir, "music-play-queue.json"))
    private val file = QueueFile(File(context.noBackupFilesDir, "active-play-queue.json"))

    @Test
    fun seedCheckpoint() {
        requireProbe()
        assertTrue(file.write(snapshot))
    }

    @Test
    fun launcherRestoresPausedThenEnqueueNextAndClearWork() {
        requireProbe()
        cacheMedia()
        launchMain()
        val player = awaitPlayer()
        await("Saved position restored") {
            player.currentItem?.uuid == "duplicate" && player.currentPosition == 5000L &&
                player.isPrepared
        }
        instrumentation.runOnMainSync {
            assertEquals(listOf("other", "duplicate", "original"), player.playQueue!!.ids())
            assertEquals(RepeatMode.ALL, player.repeatMode)
            assertTrue(player.playQueue!!.isShuffled)
            assertFalse(player.playWhenReady)
            val enqueue = checkNotNull(PlayQueue.restore(snapshot.copy(
                entries = listOf(item("next", second)),
                selectedId = "next", originalOrder = null,
            )))
            NavigationHelper.enqueueNextOnPlayer(context, enqueue)
        }
        await("Enqueue Next preserved the paused queue") {
            player.playQueue?.ids() == listOf("other", "duplicate", "next", "original") &&
                !player.playWhenReady
        }
        instrumentation.runOnMainSync {
            player.queueCheckpoint.clear { cleared ->
                assertTrue(cleared)
                player.service.stopService()
            }
        }
        await("Player closed after clear") { PlayerHolder.getInstance().player == null }
        assertEquals(QueueSnapshot.EMPTY, file.read())
    }

    @Test
    fun coldEnqueueUsesTheSavedQueueBeforeLauncherRestore() {
        requireProbe()
        assertTrue(file.write(snapshot))
        cacheMedia()
        // A foreground activity can start playback, but a non-launcher intent is not a restore.
        launchMain(launcher = false)
        val incoming = checkNotNull(PlayQueue.restore(snapshot.copy(
            entries = listOf(item("appended", second)),
            selectedId = "appended", originalOrder = null,
        )))
        instrumentation.runOnMainSync {
            ContextCompat.startForegroundService(
                context, NavigationHelper.getPlayerEnqueueIntent(
                    context, DeviceUtils.getPlayerServiceClass(), incoming
                ).putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerService.PlayerType.AUDIO.ordinal)
            )
        }
        val player = awaitPlayer()
        await("Cold enqueue appended to the saved queue") {
            player.playQueue?.ids() == listOf("other", "duplicate", "original", "appended") &&
                !player.playWhenReady
        }
    }

    @Test
    fun phoneMediaButtonsResumeAndPauseWithoutAudioFocus() {
        requireProbe()
        val player = startOfflineQueue(
            checkNotNull(PlayQueue.restore(snapshot.copy(originalOrder = null))),
            PlayerService.PlayerType.AUDIO,
        )
        try {
            assertTrue(player.service is PlayerService)
            resumeWithPhoneFocusOff(player, carFocus = true)
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            await("Media pause reached the phone player", 10_000) { !player.playWhenReady }
        } finally {
            onMain { player.service.stopService() }
        }
    }

    private fun sendMediaKey(code: Int) = onMain {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(context.packageName)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, code))
        val receiver = context.packageManager.queryBroadcastReceivers(intent, 0).single()
        assertEquals(MediaButtonReceiver::class.java.name, receiver.activityInfo.name)
        MediaButtonReceiver().onReceive(context, intent)
    }

    // Compare the latest request since the bounded diagnostic buffer can wrap during a run.
    private fun lastFocusRequest() = AudioPlaybackDiagnostics.copyableTrace().lineSequence()
        .lastOrNull { "focus request " in it }

    private fun assertCarFocusBeforePlayback(before: String?) {
        val request = checkNotNull(lastFocusRequest())
        assertTrue(request != before)
        assertTrue(request, "focus request result=${AudioManager.AUDIOFOCUS_REQUEST_GRANTED}" in request)
        assertTrue(request, "playing=false" in request)
    }

    private fun resumeWithPhoneFocusOff(player: Player, carFocus: Boolean) {
        withPhoneFocusOff(carFocus) {
            onMain {
                assertSame(player, App.getApp().carConnectionState.activePlayer)
                assertFalse(player.playWhenReady)
            }
            val before = lastFocusRequest()
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            await("Media play reached the paused player", 10_000) { player.isPlaying }
            if (carFocus && player.service is PlayerServiceForAuto) {
                assertCarFocusBeforePlayback(before)
            } else {
                val request = checkNotNull(lastFocusRequest())
                assertTrue(request != before)
                assertTrue(request, "focus request skipped by setting" in request)
            }
        }
    }

    private fun <T> withPhoneFocusOff(carFocus: Boolean? = null, action: () -> T): T {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val phoneKey = context.getString(R.string.require_audio_focus_key)
        val carKey = context.getString(R.string.android_auto_audio_focus_key)
        val original = prefs.all
        try {
            val settings = prefs.edit().putBoolean(phoneKey, false)
            if (carFocus == null) settings.remove(carKey) else settings.putBoolean(carKey, carFocus)
            settings.apply()
            return action()
        } finally {
            val restore = prefs.edit()
            for (key in listOf(phoneKey, carKey)) {
                val value = original[key] as? Boolean
                if (value == null) restore.remove(key) else restore.putBoolean(key, value)
            }
            restore.apply()
        }
    }

    // Android Auto defaults to disabled on Android 12 and earlier.
    private fun withAndroidAuto(action: () -> Unit) {
        requireProbe()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val key = context.getString(R.string.disable_android_auto_key)
        val disabled = prefs.all[key] as? Boolean
        try {
            onMain {
                prefs.edit().putBoolean(key, false).apply()
                DeviceUtils.updateAndroidAutoComponentState(context)
            }
            action()
        } finally {
            onMain {
                if (disabled == null) prefs.edit().remove(key).apply()
                else prefs.edit().putBoolean(key, disabled).apply()
                DeviceUtils.updateAndroidAutoComponentState(context)
            }
        }
    }

    @Test
    fun androidAutoPreviewsSavedMusicAndPlainPlayRestoresIt() = withAndroidAuto {
        val connection = App.getApp().carConnectionState
        val component = ComponentName(context, PlayerServiceForAuto::class.java)
        val expected = QueueSnapshot(
            listOf(item("first", first), item("selected", second)),
            "selected", 5000, RepeatMode.OFF.ordinal, null, null, musicMode = true
        )
        launchMain(launcher = false)
        awaitQueueWrites()
        val previousMusic = musicFile.read()
        val previousVideo = file.read()
        val browser = onMain {
            MediaBrowserCompat(context, component, object : MediaBrowserCompat.ConnectionCallback() {}, null)
        }
        try {
            assertTrue(musicFile.write(expected))
            withPhoneFocusOff {
                val before = lastFocusRequest()
                onMain { browser.connect() }
                await("Browser bound before projection") { browser.isConnected }
                val controller = onMain {
                    connection.onChanged(CarConnection.CONNECTION_TYPE_PROJECTION)
                    MediaControllerCompat(context, browser.sessionToken)
                }
                await("Saved Music appears paused") {
                    controller.playbackState?.state == PlaybackStateCompat.STATE_PAUSED
                }
                onMain {
                    assertEquals("selected", controller.metadata.getString(MediaMetadataCompat.METADATA_KEY_TITLE))
                    assertEquals(5000L, controller.playbackState.position)
                    assertEquals(1L, controller.playbackState.activeQueueItemId)
                    assertTrue(controller.playbackState.actions and PlaybackStateCompat.ACTION_PLAY != 0L)
                    assertEquals(listOf("first", "selected"), controller.queue.map { it.description.mediaId })
                    assertNull(connection.activePlayer)
                    assertEquals(before, lastFocusRequest())
                    DurableQueueStore.write(context, true, QueueSnapshot.EMPTY, true) {}
                }
                await("Clearing saved Music removes the preview") {
                    controller.playbackState?.state == PlaybackStateCompat.STATE_NONE &&
                        controller.metadata == null && controller.queue.isNullOrEmpty() &&
                        controller.playbackState.customActions.isNullOrEmpty()
                }
                onMain {
                    DurableQueueStore.write(context, true, expected, true) {}
                }
                await("A new saved queue refreshes the idle session") {
                    controller.playbackState?.state == PlaybackStateCompat.STATE_PAUSED
                }
                onMain {
                    connection.onChanged(CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
                    assertNull(controller.metadata)
                    connection.onChanged(CarConnection.CONNECTION_TYPE_PROJECTION)
                }
                await("Same browser can reconnect without starting audio") {
                    controller.playbackState?.state == PlaybackStateCompat.STATE_PAUSED
                }
                onMain {
                    val state = controller.playbackState
                    assertTrue(state.actions and PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE != 0L)
                    assertEquals(PlayerService.ACTION_SHUFFLE, state.customActions.first().action)
                    controller.transportControls.sendCustomAction(PlayerService.ACTION_SHUFFLE, null)
                }
                await("Shuffle updates the saved queue without playing it") {
                    controller.playbackState.customActions.firstOrNull()?.icon == R.drawable.exo_controls_shuffle_on
                }
                onMain {
                    controller.transportControls.play()
                    controller.transportControls.pause()
                    controller.transportControls.setShuffleMode(PlaybackStateCompat.SHUFFLE_MODE_NONE)
                }
                await("Pause cancels an idle Play while Shuffle still updates the preview") {
                    controller.playbackState.state == PlaybackStateCompat.STATE_PAUSED &&
                        controller.playbackState.customActions.firstOrNull()?.icon == R.drawable.exo_controls_shuffle_off
                }
                cacheMedia()
                onMain {
                    assertNull(connection.activePlayer)
                    assertEquals(5000L, controller.playbackState.position)
                    assertEquals(before, lastFocusRequest())
                    controller.transportControls.play()
                    controller.transportControls.setShuffleMode(PlaybackStateCompat.SHUFFLE_MODE_ALL)
                }
                await("Play followed immediately by Shuffle restores the selected track") {
                    val player = connection.activePlayer
                    player?.playQueue?.item?.uuid == "selected" && player.playQueue?.isShuffled == true && player.isPlaying &&
                        player.currentPosition >= 5000 && controller.playbackState?.state == PlaybackStateCompat.STATE_PLAYING
                }
                assertCarFocusBeforePlayback(before)
                onMain {
                    val player = checkNotNull(connection.activePlayer)
                    assertEquals(controller.sessionToken, player.mediaSessionManager?.sessionToken)
                    assertEquals(listOf("first", "selected"), player.playQueue!!.ids())
                    controller.transportControls.pause()
                }
                await("Live controls still pause") { connection.activePlayer?.playWhenReady == false }
                checkCarShuffleControls(controller)
                assertEquals(previousVideo, file.read())
            }
        } finally {
            onMain {
                connection.onChanged(CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
                browser.disconnect()
                DurableQueueStore.write(context, true, previousMusic ?: QueueSnapshot.EMPTY, true) {}
            }
        }
    }

    private fun checkCarShuffleControls(controller: MediaControllerCompat) {
        val connection = App.getApp().carConnectionState
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val key = context.getString(R.string.android_auto_prioritize_shuffle_key)
        val seekKey = context.getString(R.string.seek_on_media_button_events_key)
        val speedKey = context.getString(R.string.playback_speed_key)
        val original = prefs.all
        try {
            onMain { prefs.edit().putBoolean(key, false).putBoolean(seekKey, false).apply() }
            onMain {
                val state = controller.playbackState
                assertEquals(PlayerService.ACTION_SHUFFLE, state.customActions.first().action)
                assertEquals(R.drawable.exo_controls_shuffle_on, state.customActions.first().icon)
                assertTrue(state.customActions.any { it.action == PlayerService.ACTION_REPEAT })
                assertTrue(state.customActions.any { it.action == CarPlaybackActions.SPEED })
                assertTrue(state.actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT != 0L)
                assertTrue(state.actions and PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS != 0L)
                controller.transportControls.sendCustomAction(PlayerService.ACTION_REPEAT, null)
            }
            await("Changing repeat keeps shuffle on") {
                val player = connection.activePlayer
                player?.repeatMode == RepeatMode.ONE && player.playQueue?.isShuffled == true
            }
            val cycle = listOf(
                1.25f to R.drawable.ic_car_speed_125, 1.5f to R.drawable.ic_car_speed_150,
                1.75f to R.drawable.ic_car_speed_175, 2f to R.drawable.ic_car_speed_200,
                1f to R.drawable.ic_car_speed_100
            )
            onMain { connection.activePlayer!!.playbackSpeed = 1f }
            for ((speed, icon) in cycle) {
                onMain { controller.transportControls.sendCustomAction(CarPlaybackActions.SPEED, null) }
                await("Speed $speed changes only Music and keeps the shuffle shortcut") {
                    connection.activePlayer?.playbackSpeed == speed &&
                        prefs.getFloat(speedKey + "_music", -1f) == speed &&
                        controller.playbackState.customActions.first().action == PlayerService.ACTION_SHUFFLE &&
                        controller.playbackState.customActions.any { it.action == CarPlaybackActions.SPEED && it.icon == icon }
                }
                assertEquals(original[speedKey], prefs.all[speedKey])
            }
            onMain { controller.transportControls.sendCustomAction(PlayerService.ACTION_SHUFFLE, null) }
            await("Turning off shuffle preserves repeat and the selected track") {
                val player = connection.activePlayer
                player?.repeatMode == RepeatMode.ONE && player.playQueue?.isShuffled == false &&
                    player.playQueue?.item?.uuid == "selected" && !player.playWhenReady &&
                    controller.playbackState.customActions.firstOrNull()?.icon == R.drawable.exo_controls_shuffle_off
            }
            onMain { prefs.edit().putBoolean(key, true).apply() }
            await("Compact mode frees Previous while keeping Next and the extra Previous action") {
                val state = controller.playbackState
                state.actions and PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS == 0L &&
                    state.actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT != 0L &&
                    state.customActions.first().action == PlayerService.ACTION_SHUFFLE &&
                    state.customActions.any { it.action == PlayerService.ACTION_PLAY_PREVIOUS }
            }
            onMain { prefs.edit().putBoolean(seekKey, true).apply() }
            await("Explicit seek controls retain both slots") {
                val actions = controller.playbackState.customActions.map { it.action }
                actions.take(2) == listOf(PlayerService.ACTION_FAST_REWIND, PlayerService.ACTION_FAST_FORWARD) &&
                    PlayerService.ACTION_PLAY_PREVIOUS !in actions && PlayerService.ACTION_SHUFFLE in actions
            }
        } finally {
            val restore = prefs.edit()
            val musicSpeed = original[speedKey + "_music"] as? Float
            if (musicSpeed == null) restore.remove(speedKey + "_music")
            else restore.putFloat(speedKey + "_music", musicSpeed)
            for (setting in listOf(key, seekKey)) {
                val value = original[setting] as? Boolean
                if (value == null) restore.remove(setting) else restore.putBoolean(setting, value)
            }
            onMain { restore.apply() }
        }
    }

    @Test
    fun subscriptionPickKeepsSavedMusicAndGroupEnqueueStaysPaused() = withAndroidAuto {
        val connection = App.getApp().carConnectionState
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val browser = MediaBrowserImpl(context, {}, db)
        val preparer = MediaBrowserPlaybackPreparer(context, { message, _ -> error(message) }, {}, {}, database = db)
        val before = musicFile.read()
        val video = file.read()
        try {
            val sql = db.openHelper.writableDatabase
            sql.execSQL("INSERT INTO subscriptions(uid,service_id,url,name,notification_mode) VALUES(1,0,'s','Sub',1)")
            sql.execSQL("INSERT INTO feed_group VALUES(1,'Drive',0,0,7)")
            sql.execSQL("INSERT INTO feed_group_subscription_join VALUES(1,1,NULL)")
            fun episode(url: String) = StreamInfoItem(0, url, "Episode", StreamType.VIDEO_STREAM).apply {
                uploaderName = "Fixture"
                duration = 30
                uploadDate = DateWrapper(OffsetDateTime.now())
            }
            val manager = FeedDatabaseManager(db)
            manager.upsertAll(1, listOf(episode(second)))
            sql.execSQL("INSERT INTO stream_state SELECT uid, 6500 FROM streams")
            val group = "$ID_SUBSCRIPTIONS/group/1"
            launchMain(launcher = false)
            val fixtures = cacheMedia()
            fun choose(index: Int) {
                val id = browser.onLoadChildren(group).blockingGet()[index].mediaId!!
                // Keep this a local playback probe even after a long cold start expires a fixture.
                fixtures.forEach { (url, info) -> InfoCache.getInstance().putInfo(0, url, info, InfoType.STREAM) }
                onMain { preparer.onPrepareFromMediaId(id, true, null) }
            }
            assertTrue(musicFile.write(QueueSnapshot(
                listOf(item("saved", first)), "saved", 1000, RepeatMode.OFF.ordinal,
                null, null, musicMode = true
            )))
            onMain { connection.onChanged(CarConnection.CONNECTION_TYPE_PROJECTION) }
            choose(2)
            await("Single subscription pick starts after saved Music at the shared position") {
                val player = connection.activePlayer
                val queue = player?.playQueue
                queue?.isMusicMode == true && queue.streams.first().uuid == "saved" &&
                    queue.item?.url == second && player.isPlaying && player.currentPosition >= 6500
            }
            onMain { connection.activePlayer!!.pause() }
            await("Paused before enqueue") { connection.activePlayer?.playWhenReady == false }
            choose(0)
            await("Play all replaces only the Music queue") {
                val player = connection.activePlayer
                player?.playQueue?.size() == 1 && player.playQueue?.item?.url == second && player.isPlaying
            }
            onMain { connection.activePlayer!!.pause() }
            manager.upsertAll(1, listOf(episode(first)))
            choose(1)
            await("Enqueue appends in place without starting playback") {
                val player = connection.activePlayer
                val queue = player?.playQueue
                queue?.isMusicMode == true && queue.streams.map { it.url } == listOf(second, first) &&
                    queue.item?.url == second && !player.playWhenReady
            }
            awaitQueueWrites()
            assertEquals(video, file.read())
        } finally {
            onMain {
                preparer.dispose()
                connection.onChanged(CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
                DurableQueueStore.write(context, true, before ?: QueueSnapshot.EMPTY, true) {}
            }
            browser.dispose()
            db.close()
        }
    }

    @Test
    fun androidAutoDisconnectStopsPlaybackAndSavesTheQueuePosition() = withAndroidAuto {
        val connection = App.getApp().carConnectionState
        val previousVideo = file.read()
        val expected = QueueSnapshot(
            listOf(item("car-playing", first), item("car-next", second)),
            "car-playing", 5000, RepeatMode.OFF.ordinal, null, null,
        )

        try {
            // Exercise the default on first play, then explicit off and on for resume.
            val player = withPhoneFocusOff {
                val before = lastFocusRequest()
                val carPlayer = startOfflineQueue(
                    checkNotNull(PlayQueue.restore(expected)), PlayerService.PlayerType.AUDIO,
                    playWhenReady = true,
                ) {
                    connection.onChanged(CarConnection.CONNECTION_TYPE_PROJECTION)
                }
                await("Android Auto started the queue") { carPlayer.isPlaying }
                assertCarFocusBeforePlayback(before)
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
                await("Car playback paused after autoplay") { !carPlayer.playWhenReady }
                carPlayer
            }
            val service = player.service as PlayerServiceForAuto
            onMain {
                assertEquals(service.mediaSession.sessionToken,
                    checkNotNull(player.mediaSessionManager).sessionToken)
                val attributes = player.simpleExoPlayer.audioAttributes
                assertEquals(C.USAGE_MEDIA, attributes.usage)
                assertEquals(C.AUDIO_CONTENT_TYPE_MUSIC, attributes.contentType)
            }
            resumeWithPhoneFocusOff(player, carFocus = false)
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
            await("Media pause reached the car player", 10_000) { !player.playWhenReady }
            resumeWithPhoneFocusOff(player, carFocus = true)
            await("The car player is past the restored position") {
                player.isPlaying && player.currentPosition >= 5200L
            }
            val disconnectPosition = onMain {
                val position = player.currentPosition
                connection.onChanged(CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
                assertFalse(player.playWhenReady)
                assertFalse(player.isPlaying)
                assertNull(service.player)
                assertEquals(PlayerService::class.java, DeviceUtils.getPlayerServiceClass())
                position
            }
            awaitQueueWrites()
            val saved = checkNotNull(musicFile.read())
            assertTrue(saved.musicMode)
            assertEquals(previousVideo, file.read())
            assertEquals(expected.selectedId, saved.selectedId)
            assertTrue(saved.positionMs >= disconnectPosition)
            assertEquals(expected.entries.map { it.uuid }, saved.entries.map { it.uuid })
        } finally {
            onMain { connection.onChanged(CarConnection.CONNECTION_TYPE_NOT_CONNECTED) }
        }
    }

    @Test
    fun drawerPreviewsMusicThenExplicitlyResumesIt() {
        requireProbe()
        val expected = snapshot.copy(musicMode = true)
        awaitQueueWrites()
        assertTrue(musicFile.write(expected))
        DurableQueueStore.rememberPhoneQueue(context, true)
        cacheMedia()
        launchMain(launcher = false)

        try {
            val queueTitle = context.getString(R.string.title_activity_play_queue)
            onMain {
                val main = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().single()
                val menu = main.findViewById<NavigationView>(R.id.drawer_layout).menu
                val items = (0 until menu.size()).map(menu::getItem)
                assertFalse(items.single {
                    it.title.toString() == context.getString(R.string.now_playing)
                }.isVisible)
                val queueItem = items.single { it.title.toString() == queueTitle }
                assertTrue(menu.performIdentifierAction(queueItem.itemId, 0))
            }
            var screen: PlayQueueActivity? = null
            await("Drawer opens the queue screen", 15_000) {
                screen = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).filterIsInstance<PlayQueueActivity>()
                    .firstOrNull()
                screen != null
            }
            val queueScreen = checkNotNull(screen)
            await("Queue screen offers to restore the saved queue", 15_000) {
                queueScreen.findViewById<View>(R.id.restore_saved_queue).isShown
            }
            onMain {
                assertNull(queueScreen.player?.playQueue)
                assertTrue(queueScreen.findViewById<View>(R.id.restore_saved_queue).performClick())
            }
            await("The saved Music queue resumes from its saved position") {
                val player = queueScreen.player ?: return@await false
                player.isPrepared && player.currentPosition >= expected.positionMs &&
                    player.playWhenReady && player.playQueue?.isMusicMode == true &&
                    player.playQueue?.ids() == expected.entries.map { it.uuid } &&
                    player.repeatMode == RepeatMode.ALL && player.playQueue?.isShuffled == true &&
                    queueScreen.findViewById<View>(R.id.play_queue).isShown
            }
        } finally {
            onMain {
                PlayerHolder.getInstance().player?.service?.stopService()
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<PlayQueueActivity>().forEach { it.finish() }
            }
        }
    }

    @Test
    fun miniPlayerCloseKeepsTheQueueAndHoldingCloseCanClearIt() {
        requireProbe()
        val expected = snapshot.copy(originalOrder = null)
        val firstPlayer = startOfflineQueue(checkNotNull(PlayQueue.restore(expected)),
            PlayerService.PlayerType.AUDIO)
        val closeButton = awaitMiniPlayerClose()
        onMain { assertTrue(closeButton.performClick()) }
        await("Tapping close stops playback") { PlayerHolder.getInstance().player !== firstPlayer }
        awaitQueueWrites()
        val retained = checkNotNull(file.read())
        assertEquals(expected.selectedId, retained.selectedId)
        assertEquals(expected.entries.map { it.uuid }, retained.entries.map { it.uuid })

        val player = startOfflineQueue(checkNotNull(PlayQueue.restore(expected)),
            PlayerService.PlayerType.AUDIO)
        val reopenedClose = awaitMiniPlayerClose()
        onMain { assertTrue(reopenedClose.performLongClick()) }
        clickClearDialogButton(android.R.string.cancel)
        onMain {
            assertSame(player, PlayerHolder.getInstance().player)
            assertTrue(reopenedClose.performLongClick())
        }
        clickClearDialogButton(R.string.clear)
        await("Holding close and confirming stops playback") { PlayerHolder.getInstance().player == null }
        awaitQueueWrites()
        assertEquals(QueueSnapshot.EMPTY, file.read())
    }

    private fun awaitMiniPlayerClose(): View {
        var close: View? = null
        await("Mini-player close button is visible") {
            close = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().singleOrNull()
                ?.findViewById(R.id.overlay_close_button)
            close?.isShown == true && close?.isClickable == true
        }
        return checkNotNull(close)
    }

    private fun clickClearDialogButton(label: Int) {
        val automation = instrumentation.uiAutomation
        val title = context.getString(R.string.play_queue_stop_and_clear)
        val text = context.getString(label)
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            val root = automation.rootInActiveWindow
            if (root?.findAccessibilityNodeInfosByText(title)?.isNotEmpty() == true) {
                val button = root.findAccessibilityNodeInfosByText(text).firstOrNull {
                    it.isClickable && text.equals(it.text?.toString(), ignoreCase = true)
                }
                if (button?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
            }
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Couldn't click $text in the queue clear confirmation")
    }

    @Test
    fun detailsAddsToAnIdleMusicQueueAndLongPressInsertsNext() {
        requireProbe()
        awaitQueueWrites()
        assertTrue(file.write(QueueSnapshot.EMPTY))
        assertTrue(musicFile.write(QueueSnapshot.EMPTY))
        launchMain(launcher = false)
        val media = cacheMedia()
        onMain {
            val activity = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().first()
            val fragment = checkNotNull(
                activity.supportFragmentManager.findFragmentById(R.id.fragment_holder))
            val binding = FragmentVideoDetailBinding.inflate(activity.layoutInflater)
            val host = object : DetailActions.Host {
                override val serviceId = 0
                override var currentInfo = media.getValue(first)
                override var isLoading = true
                override val player: Player? = null
                override fun openBackgroundPlayer() = error("Unexpected background playback")
                override fun openPopupPlayer() = error("Unexpected popup playback")
                override fun playInMainPlayer() = error("Unexpected main playback")
            }
            val header = DetailHeaderBinder(fragment, binding, {}, {})
            DetailActions(fragment, binding, header, host).setup()
            val content = binding.detailContentRootLayout
            val button = content.detailControlsMusic
            assertSame(content.detailControlPanel, button.parent)
            assertSame(content.detailSecondaryControlPanel, content.detailControlsDownload.parent)
            button.performClick()
            assertFalse(button.performLongClick())
            host.isLoading = false
            assertTrue(button.performClick())
            host.currentInfo = media.getValue(second)
            assertTrue(button.performClick())
            host.currentInfo = media.getValue(first)
            assertTrue(button.performLongClick())
        }
        // All three edits were submitted synchronously by the button handlers. AtomicFile
        // treats a concurrent .new file as an interrupted write and can remove it on read.
        awaitQueueWrites()
        assertEquals("Only loaded items, with the held item next", listOf(first, first, second),
            musicFile.read()?.entries?.map { it.url })
        assertEquals(QueueSnapshot.EMPTY, file.read())
        onMain { assertNull(App.getApp().carConnectionState.activePlayer?.playQueue) }
    }

    @Test
    fun correctingAQuickAddMovesOnlyThatSlotWithoutChangingPlayback() {
        requireProbe()
        awaitQueueWrites()
        assertTrue(file.write(snapshot))
        assertTrue(musicFile.write(QueueSnapshot.EMPTY))
        launchMain(launcher = false)
        cacheMedia()
        val screen = onMain {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().first()
        }
        onMain {
            val stream = StreamInfoItem(0, second, "Quick add", StreamType.VIDEO_STREAM)
            val view = screen.findViewById<View>(android.R.id.content)
            checkNotNull(QuickEnqueue.actionFor(view, stream, false)).enqueueNext()
            // The service still has to read the saved queue before it can offer Move.
            assertNull(screen.findViewById<View>(com.google.android.material.R.id.snackbar_action))
        }
        val player = awaitPlayer()
        try {
            val queue = onMain { checkNotNull(player.playQueue) }
            await("Move to Music acts on the quick add") {
                val move = screen.findViewById<Button>(com.google.android.material.R.id.snackbar_action)
                queue.size() == snapshot.entries.size + 1 && move?.isShown == true &&
                    move.text == context.getString(R.string.queue_move_to_music) && move.performClick()
            }
            await("The earlier duplicate and the selected video are unchanged") {
                queue.ids() == snapshot.entries.map { it.uuid }
            }
            awaitQueueWrites()
            assertEquals(second, musicFile.read()?.entries?.singleOrNull()?.url)
            onMain {
                assertSame(queue, player.playQueue)
                assertEquals(snapshot.selectedId, queue.item?.uuid)
                assertFalse(player.playWhenReady)
            }
        } finally {
            onMain { player.service.stopService() }
        }
    }

    @Test
    fun theLastQueueEntryCanBeRestoredWithTheSnackbarAction() {
        requireProbe()
        val entry = snapshot.entries.first { it.uuid == snapshot.selectedId }
        assertTrue(file.write(snapshot.copy(entries = listOf(entry), originalOrder = null)))
        cacheMedia()
        launchMain()
        val player = awaitPlayer()
        await("Single entry prepared at the saved position") {
            player.isPrepared && player.currentPosition == 5000L && !player.playWhenReady
        }
        val fixtureInfo = player.currentStreamInfo.orElseThrow()

        val queue = checkNotNull(player.playQueue)
        val screen = openFullQueue(player)
        instrumentation.runOnMainSync {
            player.queueController.removeWithUndo(queue, 0, screen.findViewById(R.id.main_content))
        }
        await("Last removal leaves a visible Undo action and keeps the service alive") {
            val undo = screen.findViewById<View>(com.google.android.material.R.id.snackbar_action)
            if (!queue.isEmpty || PlayerHolder.getInstance().player !== player ||
                player.isPrepared || undo?.isShown != true
            ) return@await false
            // A fresh source is loaded after Undo. Keep this synthetic URL offline even if
            // activity startup evicted its metadata from the shared cache.
            InfoCache.getInstance().putInfo(entry.serviceId, entry.url, fixtureInfo, InfoType.STREAM)
            undo.performClick()
        }
        await("Undo restores the same entry paused at the original position") {
            player.playQueue === queue && queue.ids() == listOf(entry.uuid) &&
                player.isPrepared && player.currentPosition == 5000L && !player.playWhenReady
        }
    }

    @Test
    fun trimmingAndMovingTheQueueKeepPlaybackOnTheCurrentEntry() {
        requireProbe()
        val initial = checkNotNull(PlayQueue.restore(QueueSnapshot(
            listOf(item("played-1", first), item("played-2", second), item("playing", first),
                item("next", second), item("moved", first)),
            "playing", 5000, RepeatMode.OFF.ordinal, null, null,
        )))
        val player = startOfflineQueue(initial, PlayerService.PlayerType.VIDEO)
        val screen = openFullQueue(player)
        val queue = onMain { checkNotNull(player.playQueue) }
        onMain {
            val summary = screen.findViewById<QueuePlaytimeView>(R.id.queue_playtime)
            val otherSummary = QueuePlaytimeView(screen, null)
            assertEquals(screen.getString(R.string.play_queue_show_remaining, summary.text),
                summary.contentDescription)
            assertTrue(summary.performClick())
            assertEquals(screen.getString(R.string.play_queue_show_elapsed, summary.text),
                summary.contentDescription)
            otherSummary.update(player)
            assertEquals(summary.text.toString(), otherSummary.text.toString())
            otherSummary.clearQueue()
            player.play()
        }

        await("The fixture is playing") { player.isPlaying }
        val interruptions = mutableListOf<Boolean>()
        val listener = object : PlaybackPlayer.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                interruptions.add(isPlaying)
            }
        }
        val startPosition = onMain {
            player.simpleExoPlayer.addListener(listener)
            val before = player.currentPosition
            assertTrue(queue.removeBeforeCurrent(checkNotNull(queue.previewRemoveBeforeCurrent())))
            before
        }
        await("The new timeline keeps advancing the same source") {
            player.simpleExoPlayer.mediaItemCount == 3 &&
                player.simpleExoPlayer.currentMediaItem?.mediaId == "playing" &&
                player.simpleExoPlayer.currentMediaItemIndex == 0 &&
                player.currentPosition >= startPosition + 500L && player.isPlaying
        }
        onMain {
            player.simpleExoPlayer.removeListener(listener)
            assertTrue(interruptions.isEmpty())
            assertEquals(listOf("playing", "next", "moved"), queue.ids())
            assertTrue(queue.moveToPlayNext(checkNotNull(queue.getItem(2))))
            assertEquals(listOf("playing", "moved", "next"), queue.ids())
        }
        await("The moved item becomes next while the current item keeps playing") {
            player.simpleExoPlayer.currentMediaItem?.mediaId == "playing" && player.isPlaying &&
                player.simpleExoPlayer.getMediaItemAt(1).mediaId == "moved"
        }
        onMain { player.playNext() }
        await("Advancing plays the moved entry") {
            player.simpleExoPlayer.currentMediaItem?.mediaId == "moved" && player.isPlaying
        }
        await("The checkpoint records the edited queue") {
            file.read()?.let {
                it.entries.map { entry -> entry.uuid } == listOf("playing", "moved", "next") &&
                    it.selectedId == "moved"
            } == true
        }
    }

    @Test
    fun playingTitleBarsRevealDetailsWithoutRestartingPlayback() {
        requireProbe()
        // The first-run dialog would take focus and consume the fullscreen touch.
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val previous = prefs.all["version_code"] as Int?
        prefs.edit().putInt("version_code", BuildConfig.VERSION_CODE).apply()
        try {
            val player = startOfflineQueue(
                checkNotNull(PlayQueue.restore(snapshot.copy(originalOrder = null))),
                PlayerService.PlayerType.AUDIO
            )
            try {
                checkPlayingTitleBars(player)
            } finally {
                onMain { player.service.stopService() }
                instrumentation.waitForIdleSync()
            }
        } finally {
            val restore = prefs.edit()
            if (previous == null) restore.remove("version_code")
            else restore.putInt("version_code", previous)
            restore.apply()
        }
    }

    private fun checkPlayingTitleBars(player: Player) {
        val screen = openFullQueue(player)
        val queue = onMain { checkNotNull(player.playQueue) }
        val item = onMain { checkNotNull(queue.item) }
        val engine = onMain { player.simpleExoPlayer }
        val queuePosition = onMain { player.currentPosition }
        tap(screen.findViewById(R.id.metadata)) {
            // Tap the bar's padding, outside both text views.
            (paddingLeft / 2) to (height / 2)
        }

        var host: MainActivity? = null
        await("Queue title bar opens the current video details") {
            host = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>()
                .firstOrNull { it.intent.getStringExtra(KEY_URL) == item.url && detailsAreExpanded(it) }
            host != null
        }
        onMain {
            assertSame(queue, player.playQueue)
            assertSame(engine, player.simpleExoPlayer)
            assertTrue(player.audioPlayerSelected())
            assertFalse(player.playWhenReady)
            assertEquals(queuePosition, player.currentPosition)
            NavigationHelper.switchPlayerMode(
                checkNotNull(host), player, PlayerService.PlayerType.VIDEO, true
            )
        }

        await("Main player enters fullscreen", 15_000) {
            val activity = player.parentActivity ?: return@await false
            player.isFullscreen && activity.hasWindowFocus() && detailsAreExpanded(activity)
                && player.rootView.isLaidOut && !player.rootView.isLayoutRequested
        }
        onMain { player.showControls(0) }
        await("Fullscreen title is laid out", 15_000) {
            val title = player.binding.titleTextView
            title.isShown && title.hasWindowFocus() && title.width > 0 && !title.isLayoutRequested
                && player.binding.primaryControls.isClickable
        }
        val fullscreenPosition = onMain { player.currentPosition }
        tap(player.binding.primaryControls) {
            val title = player.binding.titleTextView
            val barLocation = IntArray(2).also(::getLocationOnScreen)
            val titleLocation = IntArray(2).also(title::getLocationOnScreen)
            // Tap the blank strip directly above the title, still inside the bar.
            val gap = titleLocation[1] - barLocation[1]
            assertTrue(gap > 0)
            (titleLocation[0] - barLocation[0] + title.width / 2) to (gap / 2)
        }
        await("Fullscreen title bar reveals the same video's details", 15_000) {
            !player.isFullscreen && player.parentActivity?.let(::detailsAreExpanded) == true
        }
        onMain {
            assertSame(queue, player.playQueue)
            assertSame(item, queue.item)
            assertSame(engine, player.simpleExoPlayer)
            assertFalse(player.playWhenReady)
            assertEquals(fullscreenPosition, player.currentPosition)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun searchSavedQueuesWithoutChangingSelection() {
        requireProbe()
        val rows = (1..30).map { n ->
            PlayerMediaItem.Builder().uuid("track$n").serviceId(0).url("$first&list=$n")
                .title("Title $n").uploader("Channel $n").duration(60)
                .streamType(StreamType.VIDEO_STREAM).build()
        }
        val saved = QueueSnapshot(rows, "track1", 3500, RepeatMode.OFF.ordinal, null, null)
        val originalVideo = file.read()
        val originalMusic = musicFile.read()
        try {
            assertTrue(file.write(saved))
            assertTrue(musicFile.write(saved.copy(musicMode = true)))
            ActivityScenario.launch(PlayQueueActivity::class.java).use { scenario ->
                lateinit var screen: PlayQueueActivity
                scenario.onActivity { screen = it }
                val list = onMain { screen.findViewById<RecyclerView>(R.id.saved_items) }
                for (tab in 0..1) {
                    onMain { screen.findViewById<TabLayout>(R.id.queue_tabs).getTabAt(tab)!!.select() }
                    await("Saved queue opens on the selected item") {
                        list.isShown && list.findViewHolderForAdapterPosition(0) != null
                    }
                    onMain {
                        val menu = screen.findViewById<Toolbar>(R.id.toolbar).menu
                        screen.onPrepareOptionsMenu(menu)
                        assertTrue(menu.findItem(R.id.action_search_queue).isVisible)
                        assertTrue(menu.performIdentifierAction(R.id.action_search_queue, 0))
                    }
                    fun results() = WindowInspector.getGlobalWindowViews()
                        .firstNotNullOfOrNull { it.findViewById<ListView>(R.id.destinations) }
                    await("Search opens") { results()?.count == 30 }
                    onMain {
                        val matches = checkNotNull(results())
                        val search = matches.rootView.findViewById<EditText>(R.id.destination_search)
                        search.setText("no match")
                        assertEquals(0, matches.count)
                        search.setText(if (tab == 0) "TITLE 29" else "channel 29")
                        assertEquals(1, matches.count)
                        matches.performItemClick(null, 0, matches.getItemIdAtPosition(0))
                    }
                    await("Search jumps to track 29") { list.findViewHolderForAdapterPosition(28) != null }
                    val after = checkNotNull((if (tab == 0) file else musicFile).read())
                    assertEquals("track1", after.selectedId)
                    assertEquals(3500L, after.positionMs)
                    onMain { assertNull(screen.player?.playQueue) }
                }
            }
        } finally {
            file.write(originalVideo ?: QueueSnapshot.EMPTY)
            musicFile.write(originalMusic ?: QueueSnapshot.EMPTY)
        }
    }

    @Test
    fun previewAndEnqueuePreserveLiveVideoThenResumeBothQueues() {
        requireProbe()
        val music = QueueSnapshot(listOf(item("song", second), item("last", first)),
            "song", 3500, RepeatMode.OFF.ordinal, null, null, true)
        val player = startOfflineQueue(checkNotNull(PlayQueue.restore(snapshot)),
            PlayerService.PlayerType.AUDIO)
        // The service receives a serialized copy. Track that instance through the preview.
        val video = onMain { checkNotNull(player.playQueue) }
        val screen = openFullQueue(player)
        val tabs = onMain { screen.findViewById<TabLayout>(R.id.queue_tabs) }
        try {
            val engine = onMain { player.simpleExoPlayer }
            onMain {
                // The offline helper may reload the source after its first seek. Repeat is
                // player state and is not part of the PlayQueue passed through the intent.
                player.setRepeatMode(RepeatMode.ALL)
                player.setPlaybackParameters(1.5f, 1.1f, true)
                player.seekTo(snapshot.positionMs)
            }
            await("Video is paused at the requested position before switching queues") {
                player.isPrepared && engine.playbackState == PlaybackPlayer.STATE_READY &&
                    !player.playWhenReady && player.currentPosition == snapshot.positionMs
            }
            onMain {
                assertEquals(RepeatMode.ALL, player.repeatMode)
                assertTrue(video.isShuffled)
                DurableQueueStore.write(context, true, music, true) { assertTrue(it) }
                tabs.getTabAt(1)!!.select()
            }
            await("Saved music is visible beside the active Video queue") {
                screen.findViewById<View>(R.id.restore_saved_queue).isShown
            }
            onMain {
                assertSame(video, player.playQueue)
                assertSame(engine, player.simpleExoPlayer)
                val incoming = music.copy(entries = listOf(item("extra", first)), selectedId = "extra")
                NavigationHelper.quickEnqueueOnPlayer(context,
                    checkNotNull(PlayQueue.restore(incoming)), true)
            }
            await("Quick enqueue refreshed the inactive list") {
                screen.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.saved_items)
                    .adapter?.itemCount == 3
            }
            onMain {
                assertSame(video, player.playQueue)
                assertEquals(snapshot.entries.map { it.uuid }, video.ids())
                assertSame(engine, player.simpleExoPlayer)
                assertFalse(player.playWhenReady)
                assertTrue(screen.findViewById<View>(R.id.restore_saved_queue).performClick())
            }
            await("Music resumes with its own repeat setting and position") {
                player.playQueue?.ids() == listOf("song", "extra", "last") && player.isPrepared &&
                    player.currentPosition >= music.positionMs && player.playWhenReady &&
                    player.repeatMode == RepeatMode.OFF
            }
            // Verify the actual checkpoint so elapsed playback cannot mask a restart at zero.
            awaitQueueWrites()
            val savedVideo = checkNotNull(file.read())
            assertEquals(snapshot.selectedId, savedVideo.selectedId)
            assertEquals(snapshot.positionMs, savedVideo.positionMs)
            assertEquals(snapshot.repeatMode, savedVideo.repeatMode)
            onMain {
                player.setPlaybackParameters(1f, 1f, false)
                tabs.getTabAt(0)!!.select()
            }
            await("Video can be resumed") {
                screen.findViewById<View>(R.id.restore_saved_queue).isShown
            }
            onMain { assertTrue(screen.findViewById<View>(R.id.restore_saved_queue).performClick()) }
            await("Video resumes on its selected entry") {
                player.currentItem?.uuid == snapshot.selectedId && player.isPrepared &&
                    player.playWhenReady && player.simpleExoPlayer.playbackState == PlaybackPlayer.STATE_READY
            }
            onMain {
                assertEquals(snapshot.entries.map { it.uuid }, player.playQueue?.ids())
                assertTrue("Video position was lost", player.currentPosition >= snapshot.positionMs)
                assertTrue(player.playQueue?.isShuffled == true)
                assertEquals(RepeatMode.ALL, player.repeatMode)
                assertEquals(1.5f, player.playbackSpeed, 0f)
                assertEquals(1.1f, player.playbackPitch, 0f)
                assertTrue(player.playbackSkipSilence)
            }
        } finally {
            onMain {
                player.service.stopService()
                screen.finish()
            }
        }
    }

    @Test
    fun theInlineQueueOpensTheFullQueueWithoutReplacingPlayback() {
        requireProbe()
        val expected = snapshot.copy(originalOrder = null)
        val player = startOfflineQueue(checkNotNull(PlayQueue.restore(expected)),
            PlayerService.PlayerType.AUDIO)
        try {
            onMain {
                val main = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().single()
                NavigationHelper.switchPlayerMode(main, player, PlayerService.PlayerType.VIDEO, false)
            }
            await("Main player is attached to the expanded details") {
                player.videoPlayerSelected() && player.parentActivity?.let(::detailsAreExpanded) == true
            }
            val queue = onMain { checkNotNull(player.playQueue) }
            val engine = onMain { player.simpleExoPlayer }
            onMain { player.queueController.onQueueClicked() }
            await("The inline queue offers to open the full queue") {
                player.binding.itemsListOpenFullQueue.isShown
            }
            onMain { assertTrue(player.binding.itemsListOpenFullQueue.performClick()) }
            await("The inline shortcut opens the full queue for the same player") {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<PlayQueueActivity>().any { it.player === player }
            }
            onMain {
                assertSame(queue, player.playQueue)
                assertSame(engine, player.simpleExoPlayer)
                assertFalse(player.playWhenReady)
            }
        } finally {
            onMain {
                player.service.stopService()
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<PlayQueueActivity>().forEach { it.finish() }
            }
        }
    }

    private fun tap(view: View, offset: View.() -> Pair<Int, Int>) {
        val (x, y) = onMain {
            val location = IntArray(2).also(view::getLocationOnScreen)
            val (dx, dy) = view.offset()
            (location[0] + dx).toFloat() to (location[1] + dy).toFloat()
        }
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                instrumentation.sendPointerSync(event)
            } finally {
                event.recycle()
            }
        }
    }

    private fun detailsAreExpanded(host: Activity): Boolean {
        val sheet = host.findViewById<View>(R.id.fragment_player_holder) ?: return false
        return BottomSheetBehavior.from(sheet).state == BottomSheetBehavior.STATE_EXPANDED
    }

    private fun startOfflineQueue(
        initial: PlayQueue,
        type: PlayerService.PlayerType,
        playWhenReady: Boolean = false,
        beforeStart: () -> Unit = {},
    ): Player {
        val ids = initial.ids()
        val selectedId = checkNotNull(initial.item).uuid
        launchMain(launcher = false)
        val fixtures = cacheMedia()
        onMain {
            beforeStart()
            ContextCompat.startForegroundService(context, NavigationHelper.getPlayerIntent(
                context, DeviceUtils.getPlayerServiceClass(), initial, false, playWhenReady,
            ).putExtra(PlayerIntentConstants.PLAYER_TYPE, type.ordinal))
        }
        val player = awaitPlayer()
        await("Requested queue is attached") { player.playQueue?.ids() == ids }
        onMain {
            fixtures.forEach { (url, info) ->
                InfoCache.getInstance().putInfo(0, url, info, InfoType.STREAM)
            }
            if (!player.isPrepared || player.currentStreamInfo.isEmpty) {
                player.reloadPlayQueueManager()
            }
        }
        await("The offline fixture is ready") {
            player.isPrepared && player.currentStreamInfo.isPresent &&
                player.simpleExoPlayer.currentMediaItem?.mediaId == selectedId
        }
        return player
    }

    private fun awaitQueueWrites() {
        val finished = CountDownLatch(1)
        DurableQueueStore.afterPendingWrites { finished.countDown() }
        assertTrue("Pending queue writes finished", finished.await(10, TimeUnit.SECONDS))
    }

    private fun requireProbe() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("durableRestartProbe") == "true")
    }

    private fun item(id: String, url: String) =
        PlayerMediaItem.Builder().uuid(id).serviceId(0).url(url).title(id).duration(30)
            .streamType(StreamType.VIDEO_STREAM).build()

    private fun PlayQueue.ids() = streams.map { it.uuid }

    private fun launchMain(launcher: Boolean = true) {
        val component = ComponentName(context, MainActivity::class.java)
        val intent = if (launcher) Intent.makeMainActivity(component)
            else Intent().setComponent(component)
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("Main activity resumed") {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .any { it is MainActivity }
        }
    }

    private fun awaitPlayer(): Player {
        var active: Player? = null
        await("Player attached") {
            active = PlayerHolder.getInstance().player
            active?.playQueue != null
        }
        return checkNotNull(active)
    }

    private fun openFullQueue(player: Player): PlayQueueActivity {
        context.startActivity(NavigationHelper.getPlayQueueActivityIntent(context)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var activity: PlayQueueActivity? = null
        await("The full queue is attached to the playing service") {
            activity = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED).filterIsInstance<PlayQueueActivity>()
                .firstOrNull { it.player === player }
            activity != null
        }
        return checkNotNull(activity)
    }

    private fun <T> onMain(action: () -> T): T {
        val task = FutureTask(action)
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    private fun await(message: String, timeoutMs: Long = 120_000, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        do {
            var ready = false
            instrumentation.runOnMainSync { ready = condition() }
            if (ready) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError(message)
    }

    private fun cacheMedia(): Map<String, StreamInfo> {
        val asset = File(context.cacheDir, "durable-queue-fixture.mp4")
        instrumentation.context.assets.open("player-mode-fixture.mp4").use { source ->
            asset.outputStream().use { source.copyTo(it) }
        }
        return listOf(first, second).associateWith { url ->
            val info = StreamInfo(0, url, url, "Saved queue fixture").apply {
                streamType = StreamType.VIDEO_STREAM
                duration = 30
                description = Description.EMPTY_DESCRIPTION
                uploaderName = "Fixture"
                videoStreams = listOf(VideoStream.Builder().setId("fixture")
                    .setContent(Uri.fromFile(asset).toString(), true).setMediaFormat(MediaFormat.MPEG_4)
                    .setResolution("144p").setIsVideoOnly(false).build())
            }
            InfoCache.getInstance().putInfo(0, url, info, InfoType.STREAM)
            info
        }
    }
}
