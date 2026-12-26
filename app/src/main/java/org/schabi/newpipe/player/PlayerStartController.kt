package org.schabi.newpipe.player

import android.content.Intent
import android.os.ResultReceiver
import android.view.View
import androidx.core.content.IntentCompat
import com.google.android.exoplayer2.C
import org.schabi.newpipe.R
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.playqueue.DurableQueueStore
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.QueueSnapshot
import org.schabi.newpipe.player.playqueue.addSelection
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.SerializedCache

/**
 * Owns playback start: resolving a service [Intent] into a start decision (replace, enqueue,
 * enqueue-next, seek-to-timestamp, resume-from-history or fresh init) and the actual playback
 * re-initialization that tears the current session down and binds the new [PlayQueue].
 *
 * [Player] keeps the primitives this controller cannot own: the ExoPlayer instance, the player
 * type and audio-only flags, and the per-player-type view setup. The controller reads and
 * reassigns them through [Player] accessors, exactly as the old inline code did.
 */
class PlayerStartController(private val player: Player) {

    companion object {
        private val nextModeRequest = java.util.concurrent.atomic.AtomicLong()
    }

    private var pendingMainModeRequest = 0L
    private val pendingEnqueues = ArrayDeque<Pair<Intent, PlayQueue>>()
    private var requestGeneration = 0L
    private var startingFromHistory = false
    private var waitingForSavedQueue = false

    fun discardPendingRequests() {
        requestGeneration++
        startingFromHistory = false
        waitingForSavedQueue = false
        pendingEnqueues.clear()
    }

    fun cancelModeRequest() {
        pendingMainModeRequest = 0L
        player.sourceController.sourceSwitchRecoveryItem = null
    }

    fun requestMainPlaybackMode(): Long {
        pendingMainModeRequest = if (isModeSwitchReady()) nextModeRequest.incrementAndGet() else 0L
        return pendingMainModeRequest
    }

    fun isMainPlaybackModeRequestCurrent(request: Long): Boolean =
        request != 0L && request == pendingMainModeRequest && isModeSwitchReady()

    fun isModeSwitchReady(): Boolean = !player.exoPlayerIsNull()
        && player.playQueue?.let { !it.isDisposed && it.item != null } == true

    fun switchPlaybackMode(target: PlayerService.PlayerType): Boolean {
        pendingMainModeRequest = 0L
        if (!isModeSwitchReady()) return false
        if (target == PlayerService.PlayerType.POPUP
            && !org.schabi.newpipe.util.PermissionHelper.isPopupEnabled(player.context)) {
            org.schabi.newpipe.util.PermissionHelper.showPopupEnablementToast(player.context)
            return false
        }
        if (player.popupPlayerSelected() && target != PlayerService.PlayerType.POPUP) {
            player.removePopupFromView()
        }
        if (target != PlayerService.PlayerType.VIDEO) player.changeFullscreen(false)
        player.setPlayerType(target)
        player.sourceController.isMainPlayerDetailsBrowsing = false
        player.sourceController.useVideoSource(target != PlayerService.PlayerType.AUDIO, true)
        player.setupElementsVisibility()
        player.setupElementsSize()
        player.updateStreamRelatedViews()
        if (player.audioPlayerSelected()) {
            player.service.removeViewFromParent()
        } else if (player.popupPlayerSelected()) {
            player.binding.root.visibility = View.VISIBLE
            player.initPopup()
            player.initPopupCloseOverlay()
        } else {
            player.binding.root.visibility = View.VISIBLE
            player.initVideoPlayer()
            player.closeItemsList()
        }
        player.notifyQueueUpdateToListeners()
        player.notifyMetadataUpdateToListeners()
        player.notifyPlaybackUpdateToListeners()
        org.schabi.newpipe.player.NotificationUtil.getInstance()
            .createNotificationIfNeededAndUpdate(player, true)
        return true
    }

    fun handleIntent(intent: Intent) {
        val intentStartupTraceId = PlaybackStartupTrace.fromIntent(intent)
        if (intentStartupTraceId > 0) {
            player.setStartupTraceId(intentStartupTraceId)
            PlaybackStartupTrace.mark(intentStartupTraceId, "service_intent_received")
        }
        // fail fast if no play queue was provided
        val queueCache = intent.getStringExtra(PlayerIntentConstants.PLAY_QUEUE_KEY) ?: return
        val newQueue = SerializedCache.getInstance().take(queueCache, PlayQueue::class.java)
            ?: return

        val handoff = intent.getStringExtra(PlayerIntentConstants.CAST_QUEUE)
        if (handoff != null && (newQueue.item?.uuid != handoff || !CastQueueTransfer.isStarting(handoff)
                || (player.service is PlayerServiceForAuto && !newQueue.isMusicMode))) return

        val enqueue = intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE, false)
            || intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_NEXT, false)
        val restoring = intent.getBooleanExtra(PlayerIntentConstants.RESTORE_DURABLE_QUEUE, false)
        if (player.service is PlayerServiceForAuto && !newQueue.isMusicMode) {
            if (restoring) return
            if (enqueue) {
                enqueueSaved(intent, newQueue)
                return
            }
            newQueue.withMusicMode()
        }
        if (restoring) {
            val generation = intent.getLongExtra(PlayerIntentConstants.QUEUE_RESTORE_GENERATION, -1)
            val explicit = intent.getBooleanExtra(PlayerIntentConstants.PLAY_WHEN_READY, false)
            if (!DurableQueueStore.isLauncherRestoreCurrent(generation) ||
                (player.service is PlayerServiceForAuto) != DeviceUtils.isUsingFromAndroidAuto()
            ) return
            // A launcher restore must never interrupt playback. A user's Resume can switch
            // queues, including when a previous Play request is still looking up history.
            if (!explicit && (player.playQueue != null || startingFromHistory || waitingForSavedQueue)) return
            if (player.playQueue?.isMusicMode == newQueue.isMusicMode) return
            if (explicit) discardPendingRequests()
            startQueue(intent, newQueue)
            return
        }
        DurableQueueStore.cancelLauncherRestore()
        if (intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_NEXT_AND_PLAY, false) &&
            player.playQueue?.isMusicMode != newQueue.isMusicMode
        ) {
            playInSavedQueue(intent, newQueue)
            return
        }
        if (enqueue && (player.playQueue == null || startingFromHistory || waitingForSavedQueue)) {
            pendingEnqueues.addLast(intent to newQueue)
            if (!startingFromHistory && !waitingForSavedQueue) {
                readDestination(newQueue.isMusicMode) { snapshot ->
                    if (snapshot != null && player.playQueue == null) {
                        restoreSavedQueue(snapshot)
                    }
                    drainEnqueues()
                }
            }
            return
        }
        if (!enqueue) discardPendingRequests()
        startQueue(intent, newQueue)
    }

    private fun readDestination(music: Boolean, ready: (QueueSnapshot?) -> Unit) {
        waitingForSavedQueue = true
        val generation = requestGeneration
        val revision = DurableQueueStore.revision(music)
        DurableQueueStore.read(player.context, music) { snapshot ->
            if (generation != requestGeneration) return@read
            // An edit in the preview may have overtaken this read.
            if (revision != DurableQueueStore.revision(music)) {
                readDestination(music, ready)
                return@read
            }
            waitingForSavedQueue = false
            ready(snapshot)
        }
    }

    private fun Intent.enqueueFeedback() = IntentCompat.getParcelableExtra(
        this, PlayerIntentConstants.ENQUEUE_FEEDBACK, ResultReceiver::class.java)

    private fun enqueueSaved(intent: Intent, incoming: PlayQueue) {
        DurableQueueStore.enqueue(player.context, incoming,
            intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_NEXT, false),
            intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_IN_ORDER, false),
            intent.enqueueFeedback())
    }

    // A single explicit selection can interrupt the other queue. Keep the rest of the
    // destination in order just as if it had already been open.
    private fun playInSavedQueue(intent: Intent, incoming: PlayQueue) {
        val item = incoming.item ?: return
        discardPendingRequests()
        readDestination(incoming.isMusicMode) { snapshot ->
            val target = snapshot?.let(PlayQueue::restore)
            intent.removeExtra(PlayerIntentConstants.ENQUEUE_NEXT_AND_PLAY)
            if (target != null) {
                if (target.item?.url != item.url || target.item?.serviceId != item.serviceId) {
                    target.insertNextAndSelect(item)
                    target.setRecovery(target.index, incoming.getRecoveryPosition(item))
                }
                intent.putExtra(PlayerIntentConstants.REPEAT_MODE, snapshot.repeatMode)
                    .putExtra(PlayerIntentConstants.RESTORE_DURABLE_QUEUE, true)
            }
            startQueue(intent, target ?: incoming)
            drainEnqueues()
        }
    }

    private fun restoreSavedQueue(snapshot: QueueSnapshot) {
        val queue = PlayQueue.restore(snapshot) ?: return
        val playerType = if (queue.isMusicMode) PlayerService.PlayerType.AUDIO
            else PlayerService.PlayerType.VIDEO
        startQueue(
            Intent()
                .putExtra(PlayerIntentConstants.RESTORE_DURABLE_QUEUE, true)
                .putExtra(PlayerIntentConstants.PLAYER_TYPE, playerType.ordinal)
                .putExtra(PlayerIntentConstants.PLAY_WHEN_READY, false)
                .putExtra(PlayerIntentConstants.REPEAT_MODE, snapshot.repeatMode),
            queue,
        )
    }

    private fun drainEnqueues() {
        while (pendingEnqueues.isNotEmpty()) {
            val (intent, queue) = pendingEnqueues.removeFirst()
            startQueue(intent, queue)
        }
        if (player.mediaSessionManager != null) {
            NotificationUtil.getInstance()
                .createNotificationAndStartForeground(player, player.service.getInstance())
        }
    }

    private fun startQueue(intent: Intent, newQueue: PlayQueue) {
        val handoff = intent.hasExtra(PlayerIntentConstants.CAST_QUEUE)
        val restoring = handoff || intent.getBooleanExtra(PlayerIntentConstants.RESTORE_DURABLE_QUEUE, false)
        val activeQueue = player.playQueue
        if (intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_NEXT_AND_PLAY, false)
            && activeQueue != null
        ) {
            val itemToPlay = newQueue.getItem() ?: return
            cancelModeRequest()
            player.saveStreamProgressState()
            activeQueue.insertNextAndSelect(itemToPlay)
            activeQueue.setRecovery(activeQueue.index, newQueue.getRecoveryPosition(itemToPlay))
            player.notifyQueueUpdateToListeners()
            player.play()
            return
        }

        val playQueue = player.playQueue
        val next = intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_NEXT, false)
        val inOrder = intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE_IN_ORDER, false)
        // Keep the active player and its mode. An All Music request also carries unread
        // pages, which must travel with the visible entries into the destination queue.
        val append = intent.getBooleanExtra(PlayerIntentConstants.ENQUEUE, false)
        if (playQueue != null && (inOrder || next || append)) {
            if (playQueue.isMusicMode == newQueue.isMusicMode) {
                playQueue.addSelection(newQueue, next, inOrder)
                intent.enqueueFeedback()?.send(0, null)
            } else {
                enqueueSaved(intent, newQueue)
            }
            return
        }

        val switchingQueues = playQueue != null && playQueue.isMusicMode != newQueue.isMusicMode
        val oldPlayerType = player.playerType
        player.setPlayerType(PlayerHelper.retrievePlayerTypeFromIntent(intent))

        cancelModeRequest()
        player.sourceController.isMainPlayerDetailsBrowsing = false
        player.setAudioOnly(player.audioPlayerSelected())

        val parametersBuilder = player.trackSelector.buildUponParameters()
        parametersBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, player.audioPlayerSelected())
        parametersBuilder.setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, player.audioPlayerSelected())
        val preferredAudioLanguage = player.prefs.getString(
            player.context.getString(R.string.preferred_audio_language_key), "original")!!
        if ("original" == preferredAudioLanguage) {
            parametersBuilder.setPreferredAudioLanguages()
        } else {
            parametersBuilder.setPreferredAudioLanguages(preferredAudioLanguage)
        }
        player.trackSelector.setParameters(parametersBuilder)

        val savedParameters = PlayerHelper.retrievePlaybackParametersFromPrefs(player, newQueue.isMusicMode)
        val playbackSpeed = savedParameters.speed
        val playbackPitch = savedParameters.pitch
        val playbackSkipSilence = PlayerHelper.retrieveSkipSilence(player, newQueue.isMusicMode)

        val samePlayQueue = !handoff && playQueue != null && playQueue.isMusicMode == newQueue.isMusicMode
            && playQueue == newQueue
        val repeatMode = RepeatShuffleController.fromExoPlayerRepeatMode(
            intent.getIntExtra(
                PlayerIntentConstants.REPEAT_MODE,
                if (switchingQueues) 0 else RepeatShuffleController.toExoPlayerRepeatMode(player.repeatMode),
            )
        )
        val playWhenReady = intent.getBooleanExtra(
            PlayerIntentConstants.PLAY_WHEN_READY, true
        )
        val isMuted = intent.getBooleanExtra(
            PlayerIntentConstants.IS_MUTED, !switchingQueues && player.isMuted()
        )

        /*
         * TODO As seen in #7427 this does not work:
         * There are 3 situations when playback shouldn't be started from scratch (zero timestamp):
         * 1. User pressed on a timestamp link and the same video should be rewound to the timestamp
         * 2. User changed a player from, for example. main to popup, or from audio to main, etc
         * 3. User chose to resume a video based on a saved timestamp from history of played videos
         * In those cases time will be saved because re-init of the play queue is a not an instant
         *  task and requires network calls
         * */
        // seek to timestamp if stream is already playing
        if (!handoff && !player.exoPlayerIsNull()
            && newQueue.size() == 1 && newQueue.getItem() != null
            && playQueue != null && playQueue.isMusicMode == newQueue.isMusicMode
            && playQueue.size() == 1 && playQueue.getItem() != null
            && newQueue.getItem()!!.url == playQueue.getItem()!!.url
            && newQueue.getRecoveryPosition(newQueue.getItem()!!) != PlayQueue.RECOVERY_UNSET
        ) {
            if (player.shouldSeek()) {
                val position = newQueue.getRecoveryPosition(newQueue.getItem()!!)
                playQueue.setRecovery(playQueue.index, position)
                player.simpleExoPlayer.seekTo(
                    playQueue.index,
                    position,
                )
            }
            reuseQueue(playWhenReady)
        } else if (!player.exoPlayerIsNull()
            && samePlayQueue
            && playQueue != null
            && !playQueue.isDisposed
        ) {
            // Do not re-init the same PlayQueue. Save time
            reuseQueue(playWhenReady)
        } else if (intent.getBooleanExtra(PlayerIntentConstants.RESUME_PLAYBACK, false)
            && PlayerHelper.isPlaybackResumeEnabled(player)
            && !samePlayQueue
            && !newQueue.isEmpty()
            && newQueue.getItem() != null
            && newQueue.getRecoveryPosition(newQueue.getItem()!!) == PlayQueue.RECOVERY_UNSET
        ) {
            val generation = requestGeneration
            startingFromHistory = true
            player.historyController.startPlaybackWithSavedProgress(
                newQueue.getItem()!!
            ) { savedMillis ->
                if (requestGeneration != generation) return@startPlaybackWithSavedProgress
                if (savedMillis != null) {
                    // resume playback only if the stream was not played to the end
                    newQueue.setRecovery(newQueue.index, savedMillis)
                }
                initPlayback(newQueue, repeatMode, playbackSpeed, playbackPitch,
                    playbackSkipSilence, playWhenReady, isMuted)
                startingFromHistory = false
                drainEnqueues()
            }
        } else {
            // Good to go...
            // In a case of equal PlayQueues we can re-init old one but only when it is disposed
            initPlayback(
                if (samePlayQueue) playQueue!! else newQueue, repeatMode, playbackSpeed,
                playbackPitch, playbackSkipSilence, playWhenReady, isMuted, restoring
            )
        }

        if (next || append) intent.enqueueFeedback()?.send(0, null)
        if (!restoring && !switchingQueues && oldPlayerType != player.playerType && player.playQueue != null) {
            player.setRecovery()
            player.reloadPlayQueueManager()
        }

        player.setupElementsVisibility()
        player.setupElementsSize()

        if (player.audioPlayerSelected()) {
            player.service.removeViewFromParent()
        } else if (player.popupPlayerSelected()) {
            player.binding.root.visibility = View.VISIBLE
            player.initPopup()
            player.initPopupCloseOverlay()
            player.binding.playPauseButton.requestFocus()
        } else {
            player.binding.root.visibility = View.VISIBLE
            player.initVideoPlayer()
            player.closeItemsList()
            // Android TV: without it focus will frame the whole player
            player.binding.playPauseButton.requestFocus()

            // Note: This is for automatically playing (when "Resume playback" is off), see #6179
            if (player.getPlayWhenReady()) {
                player.play()
            } else {
                player.pause()
            }
        }
        NavigationHelper.sendPlayerStartedEvent()
    }

    private fun reuseQueue(playWhenReady: Boolean) {
        // Apply the new intent before retrying an idle source so a paused start stays silent.
        player.playWhenReady = playWhenReady
        if (player.isStopped) player.onPrepare()
    }

    private fun initPlayback(
        queue: PlayQueue,
        repeatMode: RepeatMode,
        playbackSpeed: Float,
        playbackPitch: Float,
        playbackSkipSilence: Boolean,
        playOnReady: Boolean,
        muted: Boolean,
        restoring: Boolean = false,
    ) {
        PlaybackStartupTrace.mark(player.startupTraceId, "player_init_started")
        if (player.playQueue?.isMusicMode != queue.isMusicMode) {
            player.queueCheckpoint.save()
        }
        player.destroyPlayer()
        player.initPlayer(playOnReady)

        player.playQueue = queue
        queue.init()
        // Binding the Android Auto browser alone must not activate a second, empty session.
        player.setupMediaSession()
        val restoredItem = if (restoring) queue.item else null
        player.historyController.deferViewFor(restoredItem)
        player.sourceController.sourceSwitchRecoveryItem = restoredItem
        player.reloadPlayQueueManager()
        PlaybackStartupTrace.mark(player.startupTraceId, "media_source_manager_ready")

        player.queueController.initAdapters()

        player.simpleExoPlayer.setVolume(if (muted) 0f else 1f)
        val playQueue = player.playQueue
        if (playQueue != null) {
            player.simpleExoPlayer.setShuffleModeEnabled(playQueue.isShuffled)
        }

        player.setRepeatMode(repeatMode)
        // #6825 - Ensure that the shuffle-button is in the correct state on the UI
        player.repeatShuffleController.updateShuffleButton()
        player.setPlaybackParameters(playbackSpeed, playbackPitch, playbackSkipSilence)

        player.queueCheckpoint.attach(queue)
        player.notifyQueueUpdateToListeners()
    }
}
