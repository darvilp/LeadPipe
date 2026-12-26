package org.schabi.newpipe.player

import android.app.UiAutomation
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.ImageView
import android.widget.TextView
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.viewpager2.widget.ViewPager2
import java.io.File
import java.util.concurrent.FutureTask
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.runner.RunWith
import org.schabi.newpipe.App
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.RouterActivity
import org.schabi.newpipe.database.playlist.model.PlaylistEntity
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.local.playlist.LocalPlaylistManager
import org.schabi.newpipe.player.helper.AudioPlaybackDiagnostics
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsJsonHelper
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.InfoCache
import org.schabi.newpipe.util.NavigationHelper

/** One instrumentation process per journey on a disposable emulator. See tools/playtest. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 28)
class PlaybackPlaytest {
    @get:Rule val flow = TestName()
    private var playlistId = -1L
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val shortLink = "https://youtu.be/brwtest0002?t=5"
    private val output by lazy { File(app.getExternalFilesDir(null), "playtest").apply { mkdirs() } }
    private lateinit var main: MainActivity
    private val tvFlow get() = flow.methodName == "tvRemotePlayback"
    private val carFlow get() = flow.methodName == "androidAuto"
    private val player get() = if (carFlow) App.getApp().carConnectionState.activePlayer
        else PlayerHolder.getInstance().player
    private var enabled = false
    private fun url(i: Int) = "https://www.youtube.com/watch?v=brwtest000$i"
    private fun title(i: Int) = "Clip " + ('A' + i - 1)

    private fun <T> ui(block: () -> T): T {
        val task = FutureTask {
            // A rotation can replace the activity between two consecutive frame samples.
            ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().firstOrNull()?.let { main = it }
            block()
        }
        inst.runOnMainSync(task)
        return task.get()
    }

    private fun media(name: String): String {
        val file = File(app.cacheDir, name)
        inst.context.assets.open("playtest/$name").use { asset ->
            file.outputStream().use { asset.copyTo(it) }
        }
        return Uri.fromFile(file).toString()
    }

    // A nonempty URL advertises a continuation. The YouTube extractor reads its ID
    // only when fetching page two. Return no token so even a regression stays offline.
    private class NextCommentsPage(url: String) : Page(url) {
        override fun getId(): String? {
            requested = true
            return null
        }

        companion object {
            @Volatile var requested = false
        }
    }

    private fun seedComments() {
        NextCommentsPage.requested = false
        val link = url(1)
        val info = CommentsInfo.getInfoTemplate(NewPipe.getService(0).getCommentsExtractor(link))
        info.relatedItems = List(30) { i ->
            CommentsInfoItem(0, link, "Comment $i").apply {
                uploaderName = "Listener $i"
                commentText = Description("Comment $i", Description.PLAIN_TEXT)
            }
        }
        info.nextPage = NextCommentsPage(link)
        InfoCache.getInstance().putInfo(0, link, info, InfoItem.InfoType.COMMENT)
    }

    @Before
    fun seed() {
        assumeTrue(args.getString("disposablePlaytest") == "true")
        check(android.os.Build.FINGERPRINT.contains("generic") ||
            android.os.Build.MODEL.contains("sdk") || android.os.Build.HARDWARE.startsWith("ranchu"))
        // The x86 Android TV system image is API 28. Keep the other journeys on 29+.
        assumeTrue(if (tvFlow) DeviceUtils.isTv(app) else android.os.Build.VERSION.SDK_INT >= 29)
        enabled = true
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        org.schabi.newpipe.player.music.MusicMode.setAutoQueueEnabled(app, false)
        val withComments = flow.methodName == "miniFullscreen"
        val edit = prefs.edit().putInt("version_code", BuildConfig.VERSION_CODE)
        listOf(R.string.sponsor_block_enable_key, R.string.require_audio_focus_key,
            R.string.dearrow_enable_key, R.string.auto_queue_key, R.string.enable_watch_history_key,
            R.string.enable_playback_resume_key, R.string.start_main_player_fullscreen_key)
            .forEach { edit.putBoolean(app.getString(it), false) }
        check(edit.putString(app.getString(R.string.saved_tabs_key),
            TabsJsonHelper.getJsonToSave(listOf(Tab.Type.BLANK.tab)))
            .putString(app.getString(R.string.autoplay_key), app.getString(R.string.autoplay_always_key))
            .putString(app.getString(R.string.preferred_open_action_key), app.getString(R.string.show_info_key))
            .putStringSet(app.getString(R.string.video_tabs_key),
                if (withComments) setOf("comments", "description") else setOf("description"))
            .putString(app.getString(R.string.stream_info_selected_tab_key),
                if (withComments) "COMMENTS" else "DESCRIPTION TAB").commit())
        if (withComments) seedComments()
        val clips = (1..3).associateWith { i ->
            val letter = 'A' + i - 1
            val poster = media("$letter.png")
            StreamInfo(0, url(i), url(i), title(i)).apply {
                streamType = StreamType.VIDEO_STREAM
                duration = 60
                description = Description.EMPTY_DESCRIPTION
                setSupportComments(withComments && i == 1)
                uploaderName = "Playtest"
                thumbnailUrl = poster
                thumbnails = listOf(Image(poster, 180, 320, Image.ResolutionLevel.LOW))
                videoStreams = listOf(VideoStream.Builder().setId("video$i")
                    .setContent(media("$letter.mp4"), true).setMediaFormat(MediaFormat.MPEG_4)
                    .setResolution("180p").setIsVideoOnly(false).build())
                if (i == 2) originalUrl = shortLink
            }
        }
        if (flow.methodName == "playlistDrag") {
            check(prefs.edit().putBoolean(app.getString(R.string.grid_layout_enabled_key),
                args.getString("layout") == "grid").commit())
            val db = NewPipeDatabase.getInstance(app)
            val name = "Practice list"
            playlistId = db.playlistDAO().insert(PlaylistEntity(name, null, -1))
            LocalPlaylistManager(db).appendToPlaylist(playlistId,
                listOf(2, 1, 3).map { StreamEntity(clips.getValue(it)) }).blockingGet()
            check(prefs.edit().putString(app.getString(R.string.saved_tabs_key),
                TabsJsonHelper.getJsonToSave(listOf(Tab.PlaylistTab(playlistId, name)))).commit())
        }
        main = inst.startActivitySync(Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        ui {
            clips.values.forEach { info ->
                for (link in setOf(info.url, info.originalUrl)) {
                    InfoCache.getInstance().putInfo(0, link, info, InfoItem.InfoType.STREAM)
                }
            }
            val queue = SinglePlayQueue(clips.getValue(1))
            queue.append(requireNotNull(SinglePlayQueue(clips.getValue(3)).item))
            if (carFlow) {
                DeviceUtils.updateAndroidAutoComponentState(app)
                App.getApp().carConnectionState.onChanged(CarConnection.CONNECTION_TYPE_PROJECTION)
                ContextCompat.startForegroundService(app, NavigationHelper.getPlayerIntent(
                    app, DeviceUtils.getPlayerServiceClass(), queue.withMusicMode(), false, false
                ).putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerService.PlayerType.AUDIO.ordinal))
            } else {
                if (flow.methodName == "musicHome") queue.withMusicMode()
                NavigationHelper.playOnMainPlayer(main, queue)
            }
        }
        if (carFlow) {
            await("paused car queue") { player?.isPrepared == true && player?.playWhenReady == false }
            return
        }
        await("A started") { playing(1) }
        check(prefs.edit().putString(app.getString(R.string.autoplay_key),
            app.getString(R.string.autoplay_never_key)).commit())
        motion(1)
        log("display calibrated")
    }

    private fun playing(i: Int) = player?.simpleExoPlayer?.isPlaying == true &&
        player?.playQueue?.item?.url == url(i)

    private fun log(message: String) {
        val now = SystemClock.elapsedRealtime()
        val state = ui {
            val engine = player?.simpleExoPlayer
            val q = player?.playQueue
            "${q?.item?.title} pos=${engine?.currentPosition} playing=${engine?.isPlaying} " +
                "state=${engine?.playbackState} queue=${q?.streams?.map { it.title }}"
        }
        File(output, "steps.txt").appendText("$now $message | $state\n")
        android.util.Log.i("Playtest", "$now $message | $state")
    }

    private fun save(name: String, shot: Bitmap = inst.uiAutomation.takeScreenshot()) {
        val file = File(output, "${SystemClock.elapsedRealtime()}-$name.png")
        file.outputStream().use { check(shot.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        log(file.name)
    }

    private fun await(label: String, predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + if (tvFlow) 60_000 else 12_000
        do {
            if (ui(predicate)) return
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < end)
        error("Timed out waiting for $label")
    }

    private fun bounds(view: View?): Rect? {
        val r = Rect()
        if (view == null || !view.isShown || !view.getGlobalVisibleRect(r)) return null
        var parent: View? = view
        while (parent != null) {
            if (parent.alpha < 0.5f) return null
            parent = parent.parent as? View
        }
        val screen = IntArray(2)
        view.rootView.getLocationOnScreen(screen)
        r.offset(screen[0], screen[1])
        return r
    }

    private fun rect(id: Int) = bounds(main.findViewById(id))

    private fun tap(label: String, target: () -> Rect?) {
        await(label) { target() != null }
        SystemClock.sleep(240)
        val r = checkNotNull(ui(target)) { "Lost $label" }
        if (label == "playNextButton") save("before-next")
        log("tap $label $r")
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                r.exactCenterX(), r.exactCenterY(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            check(inst.uiAutomation.injectInputEvent(event, true))
            event.recycle()
            SystemClock.sleep(60)
        }
    }

    // Require the expected color across the player and a reversal of the left/right
    // contrast. A spinner, a still poster or a small moving overlay cannot pass.
    private fun phase(frame: Bitmap, region: Rect, i: Int): Int {
        // The embedded 16:9 surface occupies half the width of a landscape TV.
        val minWidth = if (tvFlow) 0.45 else 0.65
        if (region.width() < frame.width * minWidth || region.height() < frame.height * 0.16) return 0
        if (!Rect(0, 0, frame.width, frame.height).contains(region)) return 0
        var matches = 0
        var difference = 0
        for (x in 12..88 step 4) for (y in 30..70 step 4) {
            val pixel = frame.getPixel(region.left + region.width() * x / 100,
                region.top + region.height() * y / 100)
            val channels = intArrayOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            val level = channels[i - 1]
            if (level > maxOf(channels[i % 3], channels[(i + 1) % 3]) + 25) matches++
            if (x < 50) difference += level else if (x > 50) difference -= level
        }
        if (matches < 145 || kotlin.math.abs(difference) < 2300) return 0
        return difference.compareTo(0)
    }

    private fun motion(i: Int) {
        val end = SystemClock.elapsedRealtime() + if (tvFlow) 45_000 else 9_000
        var initial = 0
        do {
            val r = ui {
                if (tvFlow || player?.isFullscreen == true) rect(R.id.surfaceView)
                else rect(R.id.detail_thumbnail_root_layout)
            }
            val shot = inst.uiAutomation.takeScreenshot()
            val current = if (r == null) 0 else phase(shot, r, i)
            if (current != 0 && current != initial) {
                save("clip$i-phase$current", shot)
                if (initial != 0) {
                    shot.recycle()
                    return
                }
                initial = current
            }
            shot.recycle()
            SystemClock.sleep(140)
        } while (SystemClock.elapsedRealtime() < end)
        log("motion missing, bounds " + ui { rect(R.id.surfaceView) })
        check(i != 2 || ui { playing(2) && (player?.currentPosition ?: 0) > 1000 }) {
            "B stopped before the display check"
        }
        error("NO_VISIBLE_MOTION_${'A' + i - 1}")
    }

    private fun choose(action: Int) {
        val text = app.getString(action)
        log("receive short link via Show info")
        main.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(shortLink), main, RouterActivity::class.java))
        await("B details over playing A") {
            main.findViewById<TextView>(R.id.detail_video_title_view)?.text.toString() == title(2)
                && rect(R.id.detail_thumbnail_play_button) != null && playing(1)
        }
        save("browse-B")
        tap("thumbnail") { rect(R.id.detail_thumbnail_root_layout) }
        fun row(): Rect? {
            val rows = arrayListOf<View>()
            WindowInspector.getGlobalWindowViews().forEach {
                it.findViewsWithText(rows, text, View.FIND_VIEWS_WITH_TEXT)
            }
            return rows.firstNotNullOfOrNull { bounds(it) }
        }
        await("dialog option $text") { row() != null }
        save("choices")
        tap(text) { row() }
        await("dialog dismissed") { row() == null }
    }

    @Test
    fun coveredVideoControl() {
        // Deliberate fault injection. The renderer is still running behind a static poster.
        val before = ui { player!!.currentPosition }
        val cover = ui {
            val host = main.findViewById<android.view.ViewGroup>(R.id.detail_thumbnail_root_layout)
            ImageView(main).also {
                it.setImageURI(Uri.fromFile(File(app.cacheDir, "A.png")))
                it.scaleType = ImageView.ScaleType.FIT_XY
                host.addView(it, -1, -1)
            }
        }
        try {
            repeat(5) {
                SystemClock.sleep(275)
                val shot = inst.uiAutomation.takeScreenshot()
                val region = ui { checkNotNull(rect(R.id.detail_thumbnail_root_layout)) }
                if (it == 0) save("deliberately-covered", shot)
                check(phase(shot, region, 1) == 0) { "Poster mistaken for video" }
                shot.recycle()
            }
            check(ui { playing(1) && player!!.currentPosition > before + 600 })
        } finally {
            ui { (cover.parent as android.view.ViewGroup).removeView(cover) }
        }
        motion(1)
    }

    @Test
    fun playNow() {
        choose(R.string.main_player_queue_action_play_now)
        await("B selected and playing") { playing(2) }
        save("selected-B")
        motion(2)
        checkQueueAndNext(2)
    }

    @Test
    fun enqueueNext() {
        choose(R.string.enqueue_next_stream)
        await("A unchanged with B queued") { playing(1) && player?.playQueue?.size() == 3 }
        tap("return to A") { rect(R.id.now_playing_details) }
        motion(1)
        checkQueueAndNext(1)
    }

    private fun control(id: Int) {
        if (ui { rect(id) } == null) tap("show controls") { rect(R.id.surfaceView) }
        tap(app.resources.getResourceEntryName(id)) { rect(id) }
    }

    private fun checkQueueAndNext(selected: Int) {
        await("selected title") {
            main.findViewById<TextView>(R.id.detail_video_title_view)?.text.toString() == title(selected)
        }
        control(R.id.queueButton)
        await("queue panel highlights " + title(selected)) {
            val list = main.findViewById<RecyclerView>(R.id.itemsList)
            val row = list?.findViewHolderForAdapterPosition(selected - 1)?.itemView
            val label = row?.findViewById<TextView>(R.id.itemVideoTitleView)
            rect(R.id.itemsListClose) != null && row?.isSelected == true &&
                bounds(label) != null && label?.text.toString() == title(selected)
        }
        SystemClock.sleep(350)
        save("queue")
        ui {
            val q = requireNotNull(player?.playQueue)
            check(q.streams.map { it.url } == (1..3).map { url(it) } && q.index == selected - 1)
        }
        tap("close queue") { rect(R.id.itemsListClose) }
        await("panel closed") { main.findViewById<View>(R.id.itemsListPanel)?.isShown == false }
        control(R.id.playNextButton)
        await("Next") { playing(selected + 1) }
        motion(selected + 1)
    }

    private fun shell(command: String): String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    private fun audioState(label: String) {
        val audio = shell("dumpsys audio").lineSequence().filter {
            it.contains(app.packageName) || it.contains("AUDIOFOCUS_GAIN")
        }
        val session = shell("dumpsys media_session").lineSequence().filter {
            it.contains(app.packageName) || it.contains("PlaybackState {")
        }
        File(output, "audio-state.txt").appendText(
            "$label ${SystemClock.elapsedRealtime()}\n" + (audio + session).joinToString("\n") + "\n")
    }

    @Test
    fun musicHome() {
        val interruptions = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val engine = ui { player!!.simpleExoPlayer }
        val listener = object : com.google.android.exoplayer2.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) interruptions.add("stopped ${SystemClock.elapsedRealtime()}")
            }
            override fun onPositionDiscontinuity(
                oldPosition: com.google.android.exoplayer2.Player.PositionInfo,
                newPosition: com.google.android.exoplayer2.Player.PositionInfo, reason: Int
            ) {
                interruptions.add("jump ${oldPosition.positionMs} to ${newPosition.positionMs} reason=$reason")
            }
        }
        val start = ui {
            check(player!!.playQueue!!.isMusicMode)
            engine.addListener(listener)
            engine.currentPosition
        }
        try {
            log("Home")
            shell("input keyevent KEYCODE_HOME")
            await("app left foreground") { !main.hasWindowFocus() && !main.lifecycle.currentState
                .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }
            save("home")
            audioState("home")
            await("music advanced off screen") { playing(1) && engine.currentPosition >= start + 3000 }
            log("reopen from launcher")
            shell("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                "-n ${app.packageName}/${MainActivity::class.java.name}")
            await("main activity returned") { main.hasWindowFocus() && playing(1) }
            motion(1)
            audioState("returned")
            check(ui { player!!.simpleExoPlayer === engine && player!!.playQueue!!.isMusicMode })
            check(interruptions.isEmpty()) { "Interrupted Music playback: $interruptions" }
        } finally {
            ui { engine.removeListener(listener) }
        }
    }

    private fun collapse() {
        log("Back to mini-player")
        inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        await("mini-player title") {
            rect(R.id.overlay_metadata_layout) != null &&
                main.findViewById<TextView>(R.id.overlay_title_text_view)?.text.toString() == title(1)
        }
        SystemClock.sleep(400)
        save("mini")
    }

    @Test
    fun tvRemotePlayback() {
        // Send through the window, not directly to a button. Focus can move to Close
        // during the icon change even though the underlying player is paused.
        await("controls hidden") { player?.isControlsVisible == false }
        var forwardSeek = false
        val engine = ui { player!!.simpleExoPlayer }
        val listener = object : com.google.android.exoplayer2.Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: com.google.android.exoplayer2.Player.PositionInfo,
                newPosition: com.google.android.exoplayer2.Player.PositionInfo, reason: Int
            ) {
                if (reason == com.google.android.exoplayer2.Player.DISCONTINUITY_REASON_SEEK) {
                    forwardSeek = newPosition.positionMs > oldPosition.positionMs
                }
            }
        }
        ui { engine.addListener(listener) }
        try {
            inst.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
            await("seek and focus") {
                forwardSeek && player?.binding?.playPauseButton?.hasFocus() == true
            }
        } finally {
            ui { engine.removeListener(listener) }
        }
        inst.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        await("paused") { player?.playWhenReady == false }
        SystemClock.sleep(400) // wait for the play/pause icon transition
        check(ui { player?.binding?.playPauseButton?.hasFocus() == true })
        inst.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        await("resumed same clip") { playing(1) }
    }

    @Test
    fun miniFullscreen() {
        fun commentsReady(): Boolean {
            val pager = main.findViewById<ViewPager2>(R.id.view_pager) ?: return false
            val comments = pager.findViewById<RecyclerView>(R.id.items_list) ?: return false
            return pager.visibility == View.VISIBLE && pager.currentItem == 0 &&
                (comments.adapter?.itemCount ?: 0) >= 30 && comments.canScrollVertically(1)
        }
        val start = ui { player!!.currentPosition }
        await("scrollable first page of comments") { commentsReady() }
        log("first page of comments loaded")
        collapse()
        tap("mini-player title") { rect(R.id.overlay_metadata_layout) }
        motion(1)
        control(R.id.screenRotationButton)
        await("fullscreen") {
            player?.isFullscreen == true && main.hasWindowFocus() && rect(R.id.surfaceView) != null
        }
        SystemClock.sleep(700)
        save("fullscreen")
        log("fullscreen surface " + ui { rect(R.id.surfaceView) } +
            " related " + ui { rect(R.id.relatedItemsLayout) })
        await("fullscreen excludes the comments pager and sidebar from layout") {
            main.hasWindowFocus() && rect(R.id.surfaceView) != null &&
                rect(R.id.relatedItemsLayout) == null &&
                main.findViewById<View>(R.id.view_pager)?.visibility == View.GONE &&
                main.findViewById<View>(R.id.tab_layout)?.visibility == View.GONE
        }
        motion(1)
        control(R.id.screenRotationButton)
        await("exit fullscreen") { player?.isFullscreen == false && main.hasWindowFocus() }
        await("comments restored") { commentsReady() }
        motion(1)
        check(!NextCommentsPage.requested) { "Hidden comments requested page two" }
        log("comments restored without requesting page two")
        check(ui { playing(1) && player!!.currentPosition > start })
    }

    @Test
    fun queueRotation() {
        collapse()
        tap("mini-player queue") { rect(R.id.overlay_play_queue_button) }
        fun checkRows(label: String, orientation: Int) {
            await(label) {
                val activity = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).filterIsInstance<PlayQueueActivity>()
                    .firstOrNull() ?: return@await false
                if (!activity.hasWindowFocus() || activity.resources.configuration.orientation != orientation)
                    return@await false
                val list = activity.findViewById<RecyclerView>(R.id.play_queue)
                list.adapter?.itemCount == 2 && listOf(1, 3).withIndex().all { (index, clip) ->
                    val row = list.findViewHolderForAdapterPosition(index)?.itemView
                    val name = row?.findViewById<TextView>(R.id.itemVideoTitleView)
                    bounds(name) != null && name?.text.toString() == title(clip) &&
                        row?.isSelected == (index == 0)
                }
            }
            // Rotation can still be animating after the new activity has focus.
            SystemClock.sleep(550)
            save(label)
        }
        checkRows("portrait", Configuration.ORIENTATION_PORTRAIT)
        try {
            log("rotate to landscape")
            check(inst.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90))
            checkRows("landscape", Configuration.ORIENTATION_LANDSCAPE)
            log("rotate back")
            check(inst.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0))
            checkRows("portrait-again", Configuration.ORIENTATION_PORTRAIT)
        } finally {
            inst.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
        }
    }

    private fun playlistRow(i: Int): View? {
        val views = arrayListOf<View>()
        main.window.decorView.findViewsWithText(views, title(i), View.FIND_VIEWS_WITH_TEXT)
        for (v in views.filter { it.id == R.id.itemVideoTitleView }) {
            var parent = v.parent as? View
            while (parent != null && parent !is RecyclerView) {
                if (parent.parent is RecyclerView && parent.findViewById<View>(R.id.itemHandle) != null)
                    return parent
                parent = parent.parent as? View
            }
        }
        return null
    }

    @Test
    fun playlistDrag() {
        collapse()
        fun handle(i: Int) = bounds(playlistRow(i)?.findViewById(R.id.itemHandle))
        await("playlist rows") { handle(1) != null && handle(2) != null }
        val (a, b) = ui { checkNotNull(handle(1)) to checkNotNull(handle(2)) }
        val grid = b.left < a.left && b.top == a.top
        check(grid || b.top < a.top) { "Expected B before A, got $b and $a" }
        log("drag Clip B after Clip A $b to $a")
        // ItemTouchHelper switches rows only once the dragged edge passes the target.
        val dx = a.left - b.left + if (grid) b.width() / 3 else 0
        val dy = a.top - b.top + if (grid) 0 else b.height() / 4
        val down = SystemClock.uptimeMillis()
        fun drag(action: Int, progress: Float) {
            // Grip close to the edge next to quick enqueue, not the handle's center.
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                b.left + b.width() * (if (grid) 0.5f else 0.18f) + dx * progress,
                b.top + b.height() * (if (grid) 0.18f else 0.5f) + dy * progress, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            check(inst.uiAutomation.injectInputEvent(event, true))
            event.recycle()
        }
        drag(MotionEvent.ACTION_DOWN, 0f)
        for (step in 1..18) {
            SystemClock.sleep(24)
            drag(MotionEvent.ACTION_MOVE, step / 18f)
        }
        SystemClock.sleep(120)
        save("dragging")
        drag(MotionEvent.ACTION_UP, 1f)
        await("A before B") {
            val first = handle(1) ?: return@await false
            val second = handle(2) ?: return@await false
            if (grid) first.left < second.left else first.top < second.top
        }
        SystemClock.sleep(450)
        save("reordered")
        check(ui { playing(1) && player?.playQueue?.size() == 2 })
        tap("quick enqueue B") { bounds(playlistRow(2)?.findViewById(R.id.itemQuickEnqueue)) }
        await("B appended, A playing") {
            playing(1) && player?.playQueue?.streams?.map { it.url } == listOf(url(1), url(3), url(2))
        }
        val manager = LocalPlaylistManager(NewPipeDatabase.getInstance(app))
        // The playlist screen debounces edits for ten seconds before writing them.
        manager.getPlaylistStreams(playlistId).filter { rows ->
            rows.map { it.streamEntity.title } == listOf(title(1), title(2), title(3))
        }.firstOrError().timeout(15, java.util.concurrent.TimeUnit.SECONDS).blockingGet()
        save("queued")
    }

    @Test
    fun androidAuto() {
        val car = ui { player!!.service as PlayerServiceForAuto }
        // Exercise the same media-session transport interface as an external controller.
        val controller = android.support.v4.media.session.MediaControllerCompat(app, car.mediaSession.sessionToken)
        val controls = controller.transportControls
        val before = AudioPlaybackDiagnostics.copyableTrace()
        log("car media play")
        controls.play()
        await("car playing A") { playing(1) }
        val request = AudioPlaybackDiagnostics.copyableTrace().removePrefix(before)
            .lineSequence().lastOrNull { "focus request " in it }
        log("car focus $request")
        check(request != null && "focus request result=1" in request && "playing=false" in request)
        audioState("car play")
        await("A progress") { (player?.currentPosition ?: 0) > 1200 }
        save("car-playing")
        log("car pause")
        controls.pause()
        await("car paused") { player?.playWhenReady == false }
        log("car resume")
        controls.play()
        await("car resumed") { playing(1) }
        log("car next")
        controls.skipToNext()
        await("car playing C") { playing(3) && (player?.currentPosition ?: 0) > 1000 }
        audioState("car next")
        save("car-next")
        check(ui { player?.playQueue?.isMusicMode == true })
        log("disconnect simulated projection")
        ui { App.getApp().carConnectionState.onChanged(CarConnection.CONNECTION_TYPE_NOT_CONNECTED) }
        await("car released") { car.player == null && !DeviceUtils.isUsingFromAndroidAuto() }
    }

    @After
    fun finish() {
        if (!enabled) return
        runCatching { save("last") }
        runCatching { inst.uiAutomation.rootInActiveWindow?.let { root ->
            File(output, "window.txt").printWriter().use { writer ->
                fun dump(node: android.view.accessibility.AccessibilityNodeInfo, depth: Int) {
                    writer.println(" ".repeat(depth) + node.viewIdResourceName + " " + node.text)
                    for (i in 0 until node.childCount) node.getChild(i)?.let { dump(it, depth + 1) }
                }
                dump(root, 0)
            }
        } }
        if (::main.isInitialized) ui {
            player?.service?.stopService()
            PlayerHolder.getInstance().stopService()
            main.finish()
        }
    }
}
