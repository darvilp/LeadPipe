package org.schabi.newpipe.player.music

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.search.filter.FilterItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.fragments.list.BaseListFragment
import org.schabi.newpipe.local.playlist.LocalPlaylistFragment
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.PlayerService.PlayerType
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem
import org.schabi.newpipe.player.playqueue.DurableQueueStore
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.NavigationHelper

/** The music view uses the existing YouTube service and player session. */
object MusicMode {
    const val ARG_ENABLED = "leadpipe_music_mode"
    const val SONGS = YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
    internal const val AUTO_QUEUE_KEY = "leadpipe_music_auto_queue"

    @JvmField
    val filters = listOf(
        SONGS,
        YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS,
        YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS,
        YoutubeSearchQueryHandlerFactory.MUSIC_PLAYLISTS,
    )

    fun autoQueueEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context).getBoolean(AUTO_QUEUE_KEY, true)

    fun setAutoQueueEnabled(context: Context, enabled: Boolean) {
        if (autoQueueEnabled(context) == enabled) return
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putBoolean(AUTO_QUEUE_KEY, enabled).apply()
        PlayerHolder.getInstance().player?.onMusicAutoQueuePreferenceChanged()
    }

    @JvmStatic
    fun filter(name: String): FilterItem {
        val factory = ServiceList.YouTube.searchQHFactory
        return factory.availableContentFilter.filterGroups
            .flatMap { it.filterItems.asList() }
            .first { it.name == name }
    }

    internal fun canonicalUrl(url: String): String {
        val handler = ServiceList.YouTube.streamLHFactory
        return try {
            handler.getUrl(handler.getId(url))
        } catch (_: ParsingException) {
            url
        }
    }

    internal fun playbackUrl(track: StreamInfoItem) =
        if (track.serviceId == ServiceList.YouTube.serviceId) canonicalUrl(track.url) else track.url

    @JvmStatic
    fun queueFor(track: StreamInfoItem): PlayQueue =
        SinglePlayQueue(track, playbackUrl(track)).withMusicMode()

    @JvmStatic
    fun playTrack(context: Context, track: StreamInfoItem) {
        val queue = queueFor(track)
        val player = PlayerHolder.getInstance().player
        val active = player?.playQueue
        if (active?.isMusicMode == true && active.item?.url == queue.item?.url) {
            player.play()
            return
        }
        val intent = NavigationHelper.getPlayerEnqueueNextAndPlayIntent(
            context, DeviceUtils.getPlayerServiceClass(), queue,
        ).putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerType.AUDIO.ordinal)
        ContextCompat.startForegroundService(context, intent)
    }

    @JvmStatic
    fun forFragment(fragment: Fragment): Boolean = when (fragment) {
        is LocalPlaylistFragment -> fragment.isMusicPlaylist
        is BaseListFragment<*, *> -> fragment.isMusicMode
        else -> fragment.arguments?.getBoolean(ARG_ENABLED) == true
    }

    internal fun queueFor(songs: List<StreamInfoItem>): PlayQueue? {
        val first = songs.firstOrNull() ?: return null
        val queue = queueFor(first)
        queue.append(songs.asSequence().drop(1).map { track ->
            PlayerMediaItem.forStreamInfoItem(track, playbackUrl(track))
        }.toList())
        return queue
    }

    @JvmStatic
    fun playQueue(context: Context, queue: PlayQueue, shuffle: Boolean) {
        if (queue.isEmpty) return
        val play = {
            if (shuffle) {
                NavigationHelper.playOnBackgroundPlayerShuffled(context, queue, false)
            } else {
                NavigationHelper.playOnBackgroundPlayer(context, queue, false)
            }
        }
        chooseQueueAction(context, { NavigationHelper.enqueueOnPlayer(context, queue) }, play)
    }

    internal fun chooseQueueAction(context: Context, enqueue: () -> Unit, play: () -> Unit) {
        val active = PlayerHolder.getInstance().player?.playQueue
        if (active?.isMusicMode == true) {
            if (active.isEmpty) play() else showQueueActions(context, enqueue, play)
            return
        }
        DurableQueueStore.read(context, true) { saved ->
            if (context is Activity && (context.isFinishing || context.isDestroyed)) return@read
            if (saved?.selectedId == null) play() else showQueueActions(context, enqueue, play)
        }
    }

    private fun showQueueActions(context: Context, enqueue: () -> Unit, play: () -> Unit) {
        val choices = arrayOf(
            context.getString(R.string.main_player_queue_action_add_to_end),
            context.getString(R.string.main_player_queue_action_replace),
        )
        AlertDialog.Builder(context)
            .setTitle(R.string.music_tab)
            .setItems(choices) { _, selected ->
                if (selected == 0) enqueue() else play()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    @JvmStatic
    fun openQueue(context: Context) {
        context.startActivity(NavigationHelper.getPlayQueueActivityIntent(context)
            .putExtra(ARG_ENABLED, true))
    }
}
