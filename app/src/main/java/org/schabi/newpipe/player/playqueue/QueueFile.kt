package org.schabi.newpipe.player.playqueue

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.subjects.PublishSubject
import org.schabi.newpipe.App
import org.schabi.newpipe.R
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.PlayerService
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.Executors

internal class QueueFile(path: File) {
    private val file = AtomicFile(path)
    private val position = AtomicFile(File(path.path + ".position"))
    private var checkpointId: String? = null
    private var previous: WeakReference<QueueSnapshot>? = null

    fun exists() = file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()

    fun read(): QueueSnapshot? = try {
        QueueSnapshot.decode(file.readFully().toString(Charsets.UTF_8), ::readPosition)
    } catch (_: FileNotFoundException) {
        null
    } catch (error: IOException) {
        Log.w("DurableQueue", "Could not read saved queue", error)
        null
    }

    // A full write always gets a new ID, even for the same selection. An interrupted
    // edit, old checkpoint, or missing position file can only fall back to the base.
    private fun readPosition(id: String): Long? = try {
        val saved = position.readFully().toString(Charsets.UTF_8)
        saved.takeIf { it.startsWith("$id ") && it.endsWith('\n') }
            ?.substring(id.length + 1, saved.length - 1)?.toLongOrNull()?.takeIf { it >= 0 }
    } catch (_: IOException) {
        null
    }

    fun write(snapshot: QueueSnapshot): Boolean {
        val id = checkpointId
        val last = previous?.get()
        if (id != null && last != null && snapshot.differsOnlyByPosition(last) &&
            file.baseFile.exists() && position.save("$id ${snapshot.positionMs}\n")
        ) {
            previous = WeakReference(snapshot)
            return true
        }

        // Never retain a queue or its resolved streams just to save the next write.
        previous = null
        checkpointId = null
        val next = snapshot.selectedId?.let { UUID.randomUUID().toString() }
        if (!file.save(snapshot.encode(next))) return false
        if (next == null) {
            // AtomicFile can log a failed rename without throwing. Verify a clear
            // before removing the old position or telling the player to close.
            if (read() != QueueSnapshot.EMPTY) return false
            position.delete()
        } else {
            checkpointId = next
            previous = WeakReference(snapshot)
        }
        return true
    }

    private fun AtomicFile.save(contents: String): Boolean {
        return try {
            val output = startWrite()
            try {
                output.write(contents.toByteArray(Charsets.UTF_8))
                finishWrite(output)
                true
            } catch (error: IOException) {
                failWrite(output)
                throw error
            }
        } catch (error: IOException) {
            Log.w("DurableQueue", "Could not save queue", error)
            false
        }
    }
}

/** Only accessed on the queue disk executor. The pre-split file becomes the Video slot. */
internal class QueueFiles(val directory: File) {
    private val video = QueueFile(File(directory, "active-play-queue.json"))
    private val music = QueueFile(File(directory, "music-play-queue.json"))

    // Copy before clearing. If the process dies between writes, reads still never show the
    // legacy Music queue under Video, and a newer Music checkpoint always wins.
    private fun migrate(): Boolean {
        if (music.exists() || !video.exists()) return true
        val old = video.read()
        if (old?.musicMode != true) return music.write(QueueSnapshot.EMPTY)
        if (!music.write(old) || music.read()?.encode() != old.encode()) return false
        video.write(QueueSnapshot.EMPTY)
        return true
    }

    fun read(isMusic: Boolean): QueueSnapshot? {
        if (!migrate() && isMusic) return video.read()?.takeIf { it.musicMode }
        return (if (isMusic) music else video).read()
            ?.takeIf { it.selectedId == null || it.musicMode == isMusic }
    }

    fun write(isMusic: Boolean, snapshot: QueueSnapshot): Boolean {
        require(snapshot.selectedId == null || snapshot.musicMode == isMusic)
        if (!migrate()) return false
        return (if (isMusic) music else video).write(snapshot)
    }

    // Read and edit on the queue executor so consecutive taps see the latest order.
    fun shuffleMusic(enabled: Boolean?): Boolean {
        val saved = read(true) ?: return false
        val queue = PlayQueue.restore(saved) ?: return false
        if (enabled == queue.isShuffled) return true
        if (queue.isShuffled) queue.unshuffle() else queue.shuffle()
        return write(true, queue.snapshot(saved.positionMs, saved.repeatMode))
    }

    fun enqueue(incoming: PlayQueue, next: Boolean, ordered: Boolean): Boolean {
        val music = incoming.isMusicMode
        val saved = read(music)
        val target = saved?.let(PlayQueue::restore)
        val updated = if (target == null) {
            incoming.snapshot(0, 0)
        } else {
            target.addSelection(incoming, next, ordered)
            target.snapshot(saved.positionMs, saved.repeatMode)
        }
        return write(music, updated)
    }
}

/** Use the same insertion rules for the live queue and for an offline edit. */
internal fun PlayQueue.addSelection(incoming: PlayQueue, next: Boolean, ordered: Boolean) {
    require(isMusicMode == incoming.isMusicMode)
    copyPlaylistResumes(incoming)
    when {
        incoming is AllMusicPlayQueue -> incoming.enqueueInto(this, next, ordered)
        ordered || next -> enqueueInOrder(incoming.streams, next)
        else -> append(incoming.streams)
    }
}

/** Disk edits, switches and checkpoints are serialized. Only the live queue owns a player. */
internal object DurableQueueStore {
    private val disk = Executors.newSingleThreadExecutor()
    // All mutations share the disk executor, including edits made to an inactive queue.
    private var writer: QueueFiles? = null
    private val main = Handler(Looper.getMainLooper())
    private var launcherGeneration = 0L
    private val changes = PublishSubject.create<Boolean>()
    private val revisions = LongArray(2)
    private const val LAST_PHONE_QUEUE = "last_phone_music_queue"

    private fun preferences(context: Context) =
        context.getSharedPreferences("play_queues", Context.MODE_PRIVATE)

    fun rememberPhoneQueue(context: Context, music: Boolean) {
        preferences(context).edit { putBoolean(LAST_PHONE_QUEUE, music) }
    }

    fun preferred(context: Context): Boolean = DeviceUtils.isUsingFromAndroidAuto() ||
        preferences(context).getBoolean(LAST_PHONE_QUEUE, false)

    fun changes(): Observable<Boolean> = changes.hide()

    fun read(context: Context, music: Boolean, result: (QueueSnapshot?) -> Unit) {
        val app = context.applicationContext
        disk.execute {
            val saved = QueueFiles(app.noBackupFilesDir).read(music)
            main.post { result(saved) }
        }
    }

    fun hasMusic(context: Context): Single<Boolean> = Single.create { observer ->
        val app = context.applicationContext
        disk.execute {
            if (!observer.isDisposed) {
                observer.onSuccess(QueueFiles(app.noBackupFilesDir).read(true)?.selectedId != null)
            }
        }
    }

    fun readPreferred(context: Context, result: (QueueSnapshot?) -> Unit) {
        val app = context.applicationContext
        val music = preferred(app)
        val legacy = !music && !preferences(app).contains(LAST_PHONE_QUEUE)
        disk.execute {
            val files = QueueFiles(app.noBackupFilesDir)
            val saved = files.read(music)
            val selected = if (legacy && saved?.selectedId == null) files.read(true) else saved
            main.post { result(selected) }
        }
    }

    fun revision(music: Boolean) = revisions[if (music) 1 else 0]

    private fun submit(context: Context, music: Boolean, notify: Boolean,
                       edit: (QueueFiles) -> Boolean, result: (Boolean) -> Unit) {
        val app = context.applicationContext
        revisions[if (music) 1 else 0]++
        disk.execute {
            val directory = app.noBackupFilesDir
            val files = writer?.takeIf { it.directory == directory }
                ?: QueueFiles(directory).also { writer = it }
            val saved = edit(files)
            main.post {
                if (saved && notify) changes.onNext(music)
                result(saved)
            }
        }
    }

    fun write(context: Context, music: Boolean, snapshot: QueueSnapshot, notify: Boolean,
              result: (Boolean) -> Unit) {
        submit(context, music, notify, { it.write(music, snapshot) }, result)
    }

    fun shuffleMusic(context: Context, enabled: Boolean?, result: (Boolean) -> Unit) {
        submit(context, true, true, { it.shuffleMusic(enabled) }, result)
    }

    fun edit(context: Context, music: Boolean, change: (QueueFiles) -> Boolean,
             result: (Boolean) -> Unit) {
        cancelLauncherRestore()
        submit(context, music, true, change, result)
    }

    @JvmStatic
    @JvmOverloads
    fun enqueue(context: Context, incoming: PlayQueue, next: Boolean, ordered: Boolean,
                feedback: android.os.ResultReceiver? = null) {
        val app = context.applicationContext
        edit(app, incoming.isMusicMode, { it.enqueue(incoming, next, ordered) }) { saved ->
            if (!saved) Toast.makeText(app, R.string.queue_save_failed, Toast.LENGTH_SHORT).show()
            else feedback?.send(0, null)
        }
    }

    @JvmStatic
    fun cancelLauncherRestore() {
        launcherGeneration++
    }

    @JvmStatic
    fun isLauncherRestoreCurrent(generation: Long): Boolean = generation == launcherGeneration

    @JvmStatic
    fun restoreFromLauncher(activity: AppCompatActivity) {
        if (PlayerHolder.getInstance().isPlayerOpen) return
        val generation = ++launcherGeneration
        val car = DeviceUtils.isUsingFromAndroidAuto()
        readPreferred(activity) { saved ->
            if (saved?.selectedId == null || car != DeviceUtils.isUsingFromAndroidAuto() ||
                !isLauncherRestoreCurrent(generation) || activity.isFinishing ||
                !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                PlayerHolder.getInstance().isPlayerOpen ||
                App.getApp().carConnectionState.activePlayer?.playQueue != null
            ) return@readPreferred
            startSaved(activity, saved, generation, play = false)
        }
    }

    /** An explicit resume may replace the other queue. Browser connection alone never calls it. */
    fun resume(context: Context, music: Boolean, selected: String? = null,
               valid: () -> Boolean = { true }, result: (Boolean) -> Unit): Long {
        val generation = ++launcherGeneration
        val version = revision(music)
        val car = DeviceUtils.isUsingFromAndroidAuto()
        read(context, music) { saved ->
            if (!valid() || saved?.selectedId == null || !isLauncherRestoreCurrent(generation) ||
                version != revision(music) || car != DeviceUtils.isUsingFromAndroidAuto() ||
                (context is AppCompatActivity && (context.isFinishing || context.isDestroyed))
            ) {
                result(false)
                return@read
            }
            val target = if (selected == null || selected == saved.selectedId) saved
                else saved.copy(selectedId = selected, positionMs = 0)
            result(startSaved(context, target, generation, play = true))
        }
        return generation
    }

    private fun startSaved(context: Context, saved: QueueSnapshot, generation: Long,
                           play: Boolean): Boolean {
        if (DeviceUtils.isUsingFromAndroidAuto() && !saved.musicMode) return false
        val queue = PlayQueue.restore(saved) ?: return false
        val intent = NavigationHelper.getPlayerIntent(
            context, DeviceUtils.getPlayerServiceClass(), queue, false, play
        ).putExtra(PlayerIntentConstants.RESTORE_DURABLE_QUEUE, true)
            .putExtra(PlayerIntentConstants.QUEUE_RESTORE_GENERATION, generation)
            .putExtra(PlayerIntentConstants.REPEAT_MODE, saved.repeatMode)
        if (saved.musicMode) {
            intent.putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerService.PlayerType.AUDIO.ordinal)
        }
        return try {
            ContextCompat.startForegroundService(context, intent) != null
        } catch (error: IllegalStateException) {
            Log.w("DurableQueue", "Could not start restored queue", error)
            false
        }
    }

    @JvmStatic
    fun afterPendingWrites(action: Runnable) {
        disk.execute { main.post(action) }
    }
}
