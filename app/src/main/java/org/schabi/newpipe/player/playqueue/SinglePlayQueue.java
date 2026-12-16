package org.schabi.newpipe.player.playqueue;

import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SinglePlayQueue extends PlayQueue {
    SinglePlayQueue(final int index, final List<PlayerMediaItem> items) {
        super(index, items);
    }

    /** Copy into an independent queue slot, even when the same song appears twice. */
    public SinglePlayQueue(final PlayerMediaItem item, final boolean music) {
        super(0, Collections.singletonList(item.withUuid(PlayerMediaItem.newUuid())));
        if (music) {
            withMusicMode();
        }
    }

    public SinglePlayQueue(final StreamInfoItem item) {
        super(0, Collections.singletonList(PlayerMediaItem.forStreamInfoItem(item)));
    }

    public SinglePlayQueue(final StreamInfoItem item, final String url) {
        super(0, Collections.singletonList(PlayerMediaItem.forStreamInfoItem(item, url)));
    }

    public SinglePlayQueue(final StreamInfo info) {
        super(0, Collections.singletonList(PlayerMediaItem.forQueueItem(info)));
        if (info.getStartPosition() > 0) {
            setRecovery(getIndex(), info.getStartPosition() * 1000);
        }
    }

    public SinglePlayQueue(final StreamInfo info, final long startPosition) {
        super(0, Collections.singletonList(PlayerMediaItem.forQueueItem(info)));
        setRecovery(getIndex(), startPosition);
    }

    public SinglePlayQueue(final List<StreamInfoItem> items, final int index) {
        super(index, playQueueItemsOf(items));
    }

    private static List<PlayerMediaItem> playQueueItemsOf(final List<StreamInfoItem> items) {
        final List<PlayerMediaItem> playQueueItems = new ArrayList<>(items.size());
        for (final StreamInfoItem item : items) {
            playQueueItems.add(PlayerMediaItem.forStreamInfoItem(item));
        }
        return playQueueItems;
    }
}
