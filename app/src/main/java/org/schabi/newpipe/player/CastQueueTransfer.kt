package org.schabi.newpipe.player

import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.java_websocket.WebSocket
import org.json.JSONObject
import org.schabi.newpipe.App
import org.schabi.newpipe.cast.CastProtocol
import org.schabi.newpipe.cast.CastQueueCodec
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.player.event.DetailPlayerEvents
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueSnapshot
import org.schabi.newpipe.plugin.PluginManager
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.ExtractorHelper
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.StreamTypeUtil
import java.util.UUID

/**
 * One transfer at a time per player. Both directions use the same exchange:
 * [get ->] offer -> ready (prepared, paused) -> commit (latest position) -> done.
 * Only the initiator can request a queue, and only on its authenticated socket.
 */
internal class CastQueueTransfer private constructor(
    private val peer: WebSocket,
    private val id: String
) {
    private val inbox = Channel<JSONObject>(4)
    private var job: Job? = null
    private var startingId: String? = null

    enum class Result { MOVED, FAILED, UNSUPPORTED, CHANGED, EMPTY, BUSY }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var current: CastQueueTransfer? = null
        private val player get() = App.getApp().carConnectionState.activePlayer

        fun isStarting(entry: String?) = entry != null && current?.startingId == entry
        fun activeOn(peer: WebSocket?) = current?.peer === peer && peer != null

        fun start(peer: WebSocket, sendLocal: Boolean, result: (Result) -> Unit) {
            if (current != null) return result(Result.BUSY)
            CastQueueTransfer(peer, UUID.randomUUID().toString()).run(sendLocal, null, result)
        }

        fun disconnected(peer: WebSocket) {
            if (activeOn(peer)) current?.job?.cancel()
        }

        /** A controller never accepts unsolicited offers or requests from a receiver. */
        fun onFrame(peer: WebSocket, message: JSONObject, receiver: Boolean) {
            val id = message.optString("id")
            if (!peer.isOpen || id.length != 36) return
            val active = current
            val op = message.optString("op")
            if (active != null && active.peer === peer && active.id == id) {
                if (op == "cancel") {
                    active.failure = Result.entries.firstOrNull {
                        it != Result.MOVED && it.name == message.optString("reason")
                    } ?: Result.FAILED
                    active.job?.cancel()
                } else if (active.inbox.trySend(message).isFailure) {
                    active.job?.cancel()
                }
            } else if (receiver && (op == "offer" || op == "get")) {
                val incoming = CastQueueTransfer(peer, id)
                if (active == null) incoming.run(op == "get", message) {}
                else incoming.cancel(Result.BUSY)
            }
        }
    }

    private var failure = Result.FAILED

    private fun run(sending: Boolean, request: JSONObject?, result: (Result) -> Unit) {
        current = this
        job = scope.launch {
            val outcome = try {
                withTimeout(90_000L) {
                    if (sending) sendQueue() else receiveQueue(request)
                }
                Result.MOVED
            } catch (_: CastQueueCodec.UnsupportedService) {
                Result.UNSUPPORTED
            } catch (_: CancellationException) {
                failure
            } catch (_: Exception) {
                failure
            }
            if (outcome != Result.MOVED) cancel(outcome)
            inbox.close()
            current = null
            result(outcome)
        }
    }

    private fun send(op: String, fields: JSONObject.() -> Unit = {}) {
        check(peer.isOpen)
        peer.send(CastProtocol.msg(CastProtocol.T_QUEUE) {
            put("id", id)
            put("op", op)
            fields()
        })
    }

    private fun cancel(reason: Result) {
        runCatching { send("cancel") { put("reason", reason.name) } }
    }

    private suspend fun expect(op: String) = inbox.receive().also { check(it.getString("op") == op) }

    private fun unchanged(condition: Boolean) {
        if (!condition) {
            failure = Result.CHANGED
            error("Queue changed")
        }
    }

    private suspend fun sendQueue() {
        val source = player
        val queue = source?.playQueue
        if (source == null || queue == null || queue.isDisposed || queue.item == null) {
            failure = Result.EMPTY
            error("No active queue")
        }
        val snapshot = queue.snapshot(source.queueCheckpoint.positionFor(queue), source.repeatMode.ordinal)
        val encoded = withContext(Dispatchers.Default) {
            CastQueueCodec.encode(snapshot) { PluginManager.getLoadedManifest(it)?.pluginId }
        }
        send("offer") { put("queue", encoded) }
        expect("ready")
        fun stillSelected() = player === source && source.playQueue === queue &&
            !queue.isDisposed && queue.item?.uuid == snapshot.selectedId
        unchanged(stillSelected() && queue.streams == snapshot.entries &&
            queue.isMusicMode == snapshot.musicMode && queue.isShuffled == (snapshot.originalOrder != null) &&
            source.repeatMode.ordinal == snapshot.repeatMode)
        val playing = source.playWhenReady && !source.currentState.isCompleted
        send("commit") {
            put("position", source.queueCheckpoint.positionFor(queue))
            put("play", playing)
        }
        expect("done")
        // Do not silence a different song if the person skipped during acknowledgement.
        if (playing && stillSelected() && source.playWhenReady) source.pause()
    }

    private suspend fun receiveQueue(request: JSONObject?) {
        val old = player?.playQueue
        val oldItem = old?.item
        val oldEntries = old?.streams?.toList()
        val offer = request ?: run { send("get"); expect("offer") }
        val snapshot = withContext(Dispatchers.Default) {
            CastQueueCodec.decode(offer.getString("queue")) { service, plugin ->
                if (plugin != null) PluginManager.getServiceIdByPluginId(plugin)
                else service.takeIf { ServiceList.getById(it) != null && PluginManager.getLoadedManifest(it) == null }
            }
        }
        val queue = requireNotNull(PlayQueue.restore(snapshot))
        val selected = requireNotNull(queue.item)
        // Resolve just the selected entry locally before replacing any existing queue.
        runInterruptible(Dispatchers.IO) {
            ExtractorHelper.getStreamInfo(selected.serviceId, selected.url, false).blockingGet()
        }
        unchanged(player?.playQueue === old && old?.item == oldItem && old?.streams == oldEntries)
        check(!DeviceUtils.isUsingFromAndroidAuto() || snapshot.musicMode)
        startPaused(queue, snapshot)
        val destination = awaitPrepared(selected.uuid)
        send("ready")
        val commit = expect("commit")
        unchanged(player === destination && destination.playQueue?.item == selected)
        if (!StreamTypeUtil.isLiveStream(selected.streamType)) {
            val position = commit.getLong("position")
            require(position >= 0)
            if (position != snapshot.positionMs) destination.seekTo(position)
        }
        val play = commit.getBoolean("play")
        try {
            if (play) {
                destination.play()
                while (!destination.isPlaying) {
                    unchanged(player === destination && destination.playQueue?.item == selected &&
                        destination.playWhenReady)
                    delay(100)
                }
            }
            send("done")
        } catch (e: Exception) {
            // A cancelled transfer must not start playing later when buffering finishes.
            if (play && player === destination && destination.playQueue?.item == selected) {
                destination.pause()
            }
            throw e
        }
        if (!snapshot.musicMode) DetailPlayerEvents.post(DetailPlayerEvents.Event.QueueReceived(selected.uuid))
    }

    private fun startPaused(queue: PlayQueue, snapshot: QueueSnapshot) {
        val context = App.getApp()
        startingId = snapshot.selectedId
        val intent = NavigationHelper.getPlayerIntent(
            context, DeviceUtils.getPlayerServiceClass(), queue, false, false
        ).putExtra(PlayerIntentConstants.CAST_QUEUE, snapshot.selectedId)
            .putExtra(PlayerIntentConstants.REPEAT_MODE, snapshot.repeatMode)
        if (snapshot.musicMode) {
            intent.putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerService.PlayerType.AUDIO.ordinal)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    private suspend fun awaitPrepared(entry: String): Player {
        var attached = false
        while (true) {
            val destination = player
            if (destination != null && destination.playQueue?.item?.uuid == entry) {
                attached = true
                if (destination.isPrepared && destination.simpleExoPlayer?.currentMediaItem?.mediaId == entry) {
                    return destination
                }
            } else unchanged(!attached)
            delay(100)
        }
    }
}
