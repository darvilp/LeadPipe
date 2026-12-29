package org.schabi.newpipe.player.mediabrowser

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.support.v4.media.MediaBrowserCompat.MediaItem
import android.support.v4.media.MediaDescriptionCompat
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.stream.StreamWithState
import org.schabi.newpipe.database.stream.model.StreamStateEntity
import org.schabi.newpipe.local.feed.FeedDisplay
import org.schabi.newpipe.player.PlayerIntentConstants
import org.schabi.newpipe.player.PlayerService
import org.schabi.newpipe.player.PlayerServiceForAuto
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.StreamTypeUtil

/** Only cached feed entries are addressable. Never resolve a channel URL from a car request. */
internal class CarSubscriptions(private val context: Context, private val database: AppDatabase) {
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    private companion object {
        const val PAGE = 30
        const val RECENT = "$ID_SUBSCRIPTIONS/recent"
        const val GROUPS = "$ID_SUBSCRIPTIONS/groups"
        const val CHANNELS = "$ID_SUBSCRIPTIONS/channels"
        const val GROUP = "$ID_SUBSCRIPTIONS/group/"
        const val CHANNEL = "$ID_SUBSCRIPTIONS/channel/"
        const val ENQUEUE = "enqueue"
    }

    fun browse(parent: String, menu: (String, String, Int, Boolean) -> MediaItem): List<MediaItem> {
        if (parent == ID_SUBSCRIPTIONS) return listOf(
            menu(RECENT, context.getString(R.string.fragment_feed_title), R.drawable.ic_rss_feed, false),
            menu(GROUPS, context.getString(R.string.feed_groups_header_title), R.drawable.ic_channels, false),
            menu(CHANNELS, context.getString(R.string.channels), R.drawable.ic_subscriptions, false)
        )
        val base = parent.substringBeforeLast('/', "")
        if (parent == GROUPS || parent == CHANNELS || base == GROUPS || base == CHANNELS) {
            val folder = if (parent == GROUPS || parent == CHANNELS) parent else base
            val offset = if (folder == parent) 0 else parent.substringAfterLast('/').toIntOrNull()
                ?.takeIf { it in 1..Int.MAX_VALUE - PAGE } ?: throw parseError(parent)
            val groups = folder == GROUPS
            val rows = if (groups) database.feedGroupDAO().page(PAGE + 1, offset).map { GROUP + it.uid to it.name }
                else database.feedDAO().cachedChannels(PAGE + 1, offset).map { CHANNEL + it.uid to it.name }
            return buildList {
                rows.take(PAGE).forEach { (id, name) ->
                    add(menu(id, name, if (groups) R.drawable.ic_channels else R.drawable.ic_person, false))
                }
                if (rows.size > PAGE) {
                    val label = if (groups) R.string.car_more_groups else R.string.car_more_channels
                    add(menu("$folder/${offset + PAGE}", context.getString(label), R.drawable.ic_expand_more, false))
                }
            }
        }
        val rows = items(parent)
        return buildList {
            if (parent.startsWith(GROUP) && rows.isNotEmpty()) {
                add(menu("$parent/$ID_PLAY_ALL", context.getString(R.string.car_play_group, rows.size),
                    R.drawable.ic_play_arrow, true))
                add(menu("$parent/$ENQUEUE", context.getString(R.string.car_enqueue_group, rows.size),
                    R.drawable.ic_queue_add, true))
            }
            for ((stream) in rows) {
                val description = MediaDescriptionCompat.Builder()
                    .setMediaId("$parent/$ID_INFO_ITEM/${stream.uid}")
                    .setTitle(stream.title)
                    .setSubtitle(stream.uploader)
                    .setIconUri(stream.thumbnailUrl?.let(Uri::parse))
                    .build()
                add(MediaItem(description, MediaItem.FLAG_PLAYABLE))
            }
        }
    }

    private fun items(parent: String): List<StreamWithState> {
        fun id(prefix: String) = parent.removePrefix(prefix).toLongOrNull()?.takeIf { it > 0 }
            ?: throw parseError(parent)
        val group = when {
            parent == RECENT || parent.startsWith(CHANNEL) -> FeedGroupEntity.GROUP_ALL_ID
            parent.startsWith(GROUP) -> id(GROUP)
            else -> throw parseError(parent)
        }
        val channel = if (parent.startsWith(CHANNEL)) id(CHANNEL) else null
        val display = if (channel == null) FeedDisplay.read(context, group) else FeedDisplay()
        val played = prefs.getBoolean(context.getString(R.string.feed_show_played_items_key), true)
        return database.feedDAO().snapshot(group, played, display.order, display.perChannel, channel, PAGE)
    }

    // Recheck membership and visibility at selection time. A stale row must never play
    // whichever video happens to have taken its place after a refresh.
    fun prepare(mediaId: String): Intent {
        val action = mediaId.substringAfterLast('/')
        val parent = mediaId.substringBeforeLast('/')
        val rows = when (action) {
            ID_PLAY_ALL, ENQUEUE -> {
                if (!parent.startsWith(GROUP)) throw parseError(mediaId)
                items(parent)
            }
            else -> {
                if (!parent.endsWith("/$ID_INFO_ITEM")) throw parseError(mediaId)
                val uid = action.toLongOrNull() ?: throw parseError(mediaId)
                items(parent.substringBeforeLast('/')).filter { it.stream.uid == uid }
            }
        }
        if (rows.isEmpty()) throw parseError(mediaId)
        val queue = SinglePlayQueue(rows.map { it.stream.toStreamInfoItem() }, 0).withMusicMode()
        if (prefs.getBoolean(context.getString(R.string.enable_watch_history_key), true) &&
            prefs.getBoolean(context.getString(R.string.enable_playback_resume_key), true)
        ) {
            rows.forEachIndexed { index, (stream, progress) ->
                if (progress != null && progress > 0 && stream.duration > 0 &&
                    !StreamTypeUtil.isLiveStream(stream.streamType) &&
                    !StreamStateEntity(stream.uid, progress).isFinished(stream.duration)
                ) queue.setPlaylistResume(index, progress)
            }
        }
        val service = PlayerServiceForAuto::class.java
        val intent = when (action) {
            ID_PLAY_ALL -> NavigationHelper.getPlayerIntent(context, service, queue, false)
            ENQUEUE -> NavigationHelper.getPlayerEnqueueIntent(context, service, queue)
                .putExtra(PlayerIntentConstants.PLAY_WHEN_READY, false)
                .putExtra(PlayerIntentConstants.ENQUEUE_IN_ORDER, true)
            else -> NavigationHelper.getPlayerEnqueueNextAndPlayIntent(context, service, queue)
        }
        return intent.putExtra(PlayerIntentConstants.PLAYER_TYPE, PlayerService.PlayerType.AUDIO.ordinal)
    }
}
