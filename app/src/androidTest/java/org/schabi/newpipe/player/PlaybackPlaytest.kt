package org.schabi.newpipe.player

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.ImageView
import android.widget.TextView
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.RouterActivity
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.settings.tabs.Tab
import org.schabi.newpipe.settings.tabs.TabsJsonHelper
import org.schabi.newpipe.util.InfoCache
import org.schabi.newpipe.util.NavigationHelper
import java.io.File
import java.util.concurrent.FutureTask

/** One instrumentation process per journey on a disposable emulator. See tools/playtest. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class PlaybackPlaytest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val shortLink = "https://youtu.be/brwtest0002?t=5"
    private val output by lazy { File(app.getExternalFilesDir(null), "playtest").apply { mkdirs() } }
    private lateinit var main: MainActivity
    private val player get() = PlayerHolder.getInstance().player
    private var enabled = false
    private fun url(i: Int) = "https://www.youtube.com/watch?v=brwtest000$i"
    private fun title(i: Int) = "Clip " + ('A' + i - 1)

    private fun <T> ui(block: () -> T): T {
        val task = FutureTask { block() }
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

    @Before
    fun seed() {
        assumeTrue(args.getString("disposablePlaytest") == "true")
        check(android.os.Build.FINGERPRINT.contains("generic") ||
            android.os.Build.MODEL.contains("sdk") || android.os.Build.HARDWARE.startsWith("ranchu"))
        enabled = true
        val prefs = PreferenceManager.getDefaultSharedPreferences(app)
        val edit = prefs.edit().putInt("version_code", BuildConfig.VERSION_CODE)
        listOf(R.string.sponsor_block_enable_key, R.string.require_audio_focus_key,
            R.string.dearrow_enable_key, R.string.auto_queue_key, R.string.enable_watch_history_key,
            R.string.enable_playback_resume_key, R.string.start_main_player_fullscreen_key)
            .forEach { edit.putBoolean(app.getString(it), false) }
        check(edit.putString(app.getString(R.string.saved_tabs_key),
            TabsJsonHelper.getJsonToSave(listOf(Tab.Type.BLANK.tab)))
            .putString(app.getString(R.string.autoplay_key), app.getString(R.string.autoplay_always_key))
            .putString(app.getString(R.string.preferred_open_action_key), app.getString(R.string.show_info_key))
            .putStringSet(app.getString(R.string.video_tabs_key), setOf("description"))
            .putString(app.getString(R.string.stream_info_selected_tab_key), "DESCRIPTION").commit())
        val clips = (1..3).associateWith { i ->
            val letter = 'A' + i - 1
            val poster = media("$letter.png")
            StreamInfo(0, url(i), url(i), title(i)).apply {
                streamType = StreamType.VIDEO_STREAM
                duration = 60
                description = Description.EMPTY_DESCRIPTION
                uploaderName = "Playtest"
                thumbnailUrl = poster
                thumbnails = listOf(Image(poster, 180, 320, Image.ResolutionLevel.LOW))
                videoStreams = listOf(VideoStream.Builder().setId("video$i")
                    .setContent(media("$letter.mp4"), true).setMediaFormat(MediaFormat.MPEG_4)
                    .setResolution("180p").setIsVideoOnly(false).build())
                if (i == 2) originalUrl = shortLink
            }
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
            NavigationHelper.playOnMainPlayer(main, queue)
        }
        await("A started") { playing(1) }
        check(prefs.edit().putString(app.getString(R.string.autoplay_key),
            app.getString(R.string.autoplay_never_key)).commit())
        motion(1)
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
        val end = SystemClock.elapsedRealtime() + 12000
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
        SystemClock.sleep(180)
        val r = checkNotNull(ui(target)) { "Lost $label" }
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
        if (region.width() < frame.width * 0.65 || region.height() < frame.height * 0.16) return 0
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
        val end = SystemClock.elapsedRealtime() + 9000
        var initial = 0
        do {
            val r = ui { rect(R.id.detail_thumbnail_root_layout) }
            val shot = inst.uiAutomation.takeScreenshot()
            val current = if (r == null) 0 else phase(shot, r, i)
            if (current != 0 && current != initial) {
                save("clip$i-phase$current", shot)
                if (initial != 0) return
                initial = current
            }
            shot.recycle()
            SystemClock.sleep(140)
        } while (SystemClock.elapsedRealtime() < end)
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
        save("queue")
        ui {
            val q = requireNotNull(player?.playQueue)
            check(q.streams.map { it.url } == (1..3).map { url(it) } && q.index == selected - 1)
        }
        tap("close queue") { rect(R.id.itemsListClose) }
        await("panel closed") { rect(R.id.itemsListClose) == null }
        control(R.id.playNextButton)
        await("Next") { playing(selected + 1) }
        motion(selected + 1)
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
