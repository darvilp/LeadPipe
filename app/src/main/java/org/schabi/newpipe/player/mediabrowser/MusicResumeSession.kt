package org.schabi.newpipe.player.mediabrowser

import android.os.Bundle
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.R
import org.schabi.newpipe.player.CarPlaybackActions
import org.schabi.newpipe.player.PlayerService
import org.schabi.newpipe.player.PlayerServiceForAuto
import org.schabi.newpipe.player.mediasession.PlayQueueNavigator
import org.schabi.newpipe.player.playqueue.DurableQueueStore
import org.schabi.newpipe.player.playqueue.QueueSnapshot

/**
 * Supplies a paused Music session until the live player's MediaSessionConnector takes over.
 * Browsing must not start a foreground service, acquire focus or load any media sources.
 */
internal class MusicResumeSession(
    private val service: PlayerServiceForAuto,
    private val session: MediaSessionCompat,
    private val preparer: MediaBrowserPlaybackPreparer,
) : MediaSessionCompat.Callback() {
    private var changes: Disposable? = null
    private var generation = 0L
    private var window = emptyList<MediaSessionCompat.QueueItem>()

    fun connect() {
        if (service.player?.mediaSessionManager != null) return
        changes?.dispose()
        changes = DurableQueueStore.changes().filter { it }.subscribe { refresh() }
        session.setCallback(this)
        refresh()
    }

    fun disconnect() {
        generation++
        changes?.dispose()
        changes = null
        preparer.dispose()
        session.setCallback(null)
        publish(null)
    }

    private fun refresh() {
        if (changes == null || service.player?.mediaSessionManager != null) return
        val request = ++generation
        DurableQueueStore.read(service, true) { saved ->
            if (request == generation && service.player?.mediaSessionManager == null) publish(saved)
        }
    }

    private fun publish(saved: QueueSnapshot?) {
        val state = PlaybackStateCompat.Builder()
        var actions = preparer.supportedPrepareActions
        val index = saved?.entries?.indexOfFirst { it.uuid == saved.selectedId } ?: -1
        if (saved == null || index < 0) {
            window = emptyList()
            session.setMetadata(null)
            session.setShuffleMode(PlaybackStateCompat.SHUFFLE_MODE_NONE)
            state.setState(PlaybackStateCompat.STATE_NONE, 0L, 0f)
        } else {
            val item = saved.entries[index]
            val metadata = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, ID_RESUME_MUSIC)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, item.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, item.uploader)
            if (item.duration > 0) {
                metadata.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, item.duration * 1000L)
            }
            session.setMetadata(metadata.build())

            // Match the live player's bounded queue, even for a large saved library.
            val size = minOf(PlayQueueNavigator.DEFAULT_MAX_QUEUE_SIZE, saved.entries.size)
            val start = (index - (size - 1) / 2).coerceIn(0, saved.entries.size - size)
            window = (start until start + size).map { position ->
                val entry = saved.entries[position]
                val description = MediaDescriptionCompat.Builder()
                    .setMediaId(entry.uuid).setTitle(entry.title).setSubtitle(entry.uploader).build()
                MediaSessionCompat.QueueItem(description, position.toLong())
            }
            val shuffled = saved.originalOrder != null
            session.setShuffleMode(if (shuffled) PlaybackStateCompat.SHUFFLE_MODE_ALL
                else PlaybackStateCompat.SHUFFLE_MODE_NONE)
            state.addCustomAction(CarPlaybackActions.shuffleButton(service, shuffled))
                .setActiveQueueItemId(index.toLong())
                .setState(PlaybackStateCompat.STATE_PAUSED, saved.positionMs, 0f)
            actions = actions or PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SKIP_TO_QUEUE_ITEM or PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE
        }
        session.setQueue(window)
        session.setPlaybackState(state.setActions(actions).build())
    }

    fun setError(message: String?, code: Int) {
        val live = service.player?.mediaSessionManager
        if (live != null) {
            live.setBrowserError(message, code)
        } else if (message != null) {
            session.setPlaybackState(PlaybackStateCompat.Builder()
                .setActions(preparer.supportedPrepareActions or PlaybackStateCompat.ACTION_PLAY)
                .setErrorMessage(code, message)
                .setState(PlaybackStateCompat.STATE_ERROR, 0L, 0f).build())
        } else if (session.controller.playbackState?.state == PlaybackStateCompat.STATE_ERROR) {
            refresh()
        }
    }

    override fun onCustomAction(action: String, extras: Bundle?) {
        if (action == PlayerService.ACTION_SHUFFLE) shuffle(null)
    }

    override fun onSetShuffleMode(shuffleMode: Int) {
        when (shuffleMode) {
            PlaybackStateCompat.SHUFFLE_MODE_NONE -> shuffle(false)
            PlaybackStateCompat.SHUFFLE_MODE_ALL, PlaybackStateCompat.SHUFFLE_MODE_GROUP -> shuffle(true)
        }
    }

    private fun shuffle(enabled: Boolean?) {
        if (window.isEmpty() || changes == null || service.player?.mediaSessionManager != null) return
        val request = generation
        DurableQueueStore.shuffleMusic(service, enabled) { saved ->
            if (!saved && request == generation && service.player?.mediaSessionManager == null) {
                setError(service.getString(R.string.queue_save_failed), PlaybackStateCompat.ERROR_CODE_APP_ERROR)
            }
        }
        preparer.onIdleShuffleSubmitted()
    }

    override fun onPrepare() = refresh()

    override fun onPlay() = preparer.resumeMusic()

    override fun onPause() = preparer.dispose()

    override fun onStop() = preparer.dispose()

    override fun onSkipToQueueItem(id: Long) {
        val entry = window.firstOrNull { it.queueId == id } ?: return
        preparer.resumeMusic(entry.description.mediaId)
    }

    override fun onPlayFromMediaId(mediaId: String, extras: Bundle?) {
        if (window.any { it.description.mediaId == mediaId }) {
            preparer.resumeMusic(mediaId)
        } else {
            preparer.onPrepareFromMediaId(mediaId, true, extras)
        }
    }

    override fun onPlayFromSearch(query: String, extras: Bundle?) {
        preparer.onPrepareFromSearch(query, true, extras)
    }
}
