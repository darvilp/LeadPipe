package org.schabi.newpipe.player.helper;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import org.schabi.newpipe.R;
import org.schabi.newpipe.player.helper.MainPlayerQueueBrowsingPolicy.Relation;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Defines the available explicit-play actions when browsing away from an active main-player item.
 */
public final class MainPlayerQueueActionPolicy {
    private MainPlayerQueueActionPolicy() {
    }

    public enum Action {
        PLAY_NOW_KEEP_QUEUE(R.string.main_player_queue_action_play_now, R.drawable.ic_playlist_play),
        ENQUEUE_NEXT(R.string.enqueue_next_stream, R.drawable.ic_next),
        ADD_TO_END(R.string.main_player_queue_action_add_to_end, R.drawable.ic_queue_add),
        REPLACE_QUEUE(R.string.main_player_queue_action_replace, R.drawable.ic_replace_queue);

        @StringRes public final int label;
        @DrawableRes public final int icon;

        Action(@StringRes final int label, @DrawableRes final int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    public static boolean shouldShowDialog(@NonNull final Relation relation,
                                           final boolean playerStopped,
                                           final int queueSize) {
        return relation == Relation.OTHER_ITEM && !playerStopped && queueSize > 0;
    }

    @Nullable
    public static QueueSnapshot snapshotOf(@Nullable final PlayQueue playQueue) {
        if (playQueue == null || playQueue.isEmpty() || playQueue.getItem() == null) {
            return null;
        }
        return new QueueSnapshot(playQueue);
    }

    public static final class QueueSnapshot {
        @NonNull
        private final PlayQueue playQueue;
        @NonNull
        private final PlayerMediaItem activeItem;
        private final int activeIndex;
        @NonNull
        private final List<PlayerMediaItem> items;

        private QueueSnapshot(@NonNull final PlayQueue playQueue) {
            this.playQueue = playQueue;
            this.activeItem = Objects.requireNonNull(playQueue.getItem());
            this.activeIndex = playQueue.getIndex();
            this.items = new ArrayList<>(playQueue.getStreams());
        }

        public boolean matches(@Nullable final PlayQueue currentQueue) {
            if (currentQueue != playQueue
                    || currentQueue.getIndex() != activeIndex
                    || currentQueue.getItem() != activeItem
                    || currentQueue.size() != items.size()) {
                return false;
            }

            for (int index = 0; index < items.size(); index++) {
                if (currentQueue.getItem(index) != items.get(index)) {
                    return false;
                }
            }
            return true;
        }
    }
}
