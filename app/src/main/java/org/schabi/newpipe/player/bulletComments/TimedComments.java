package org.schabi.newpipe.player.bulletComments;

import org.schabi.newpipe.extractor.bulletComments.BulletCommentsInfoItem;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Stable time order for the overlay, independent of the extractor's cached list. */
final class TimedComments {
    private final List<BulletCommentsInfoItem> items;
    private int next;
    private Duration position = Duration.ZERO;

    TimedComments(final List<BulletCommentsInfoItem> source) {
        items = new ArrayList<>(source);
        Collections.sort(items);
        seek(Duration.ZERO);
    }

    void seek(final Duration target) {
        int low = 0;
        int high = items.size();
        while (low < high) {
            final int mid = (low + high) >>> 1;
            if (items.get(mid).getDuration().compareTo(target) < 0) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        next = low;
        position = target;
    }

    /** Consume [position, end), leaving comments at exactly end for the next tick. */
    List<BulletCommentsInfoItem> takeUntil(final Duration end) {
        if (end.compareTo(position) < 0) {
            seek(end);
        }
        final int start = next;
        while (next < items.size() && items.get(next).getDuration().compareTo(end) < 0) {
            next++;
        }
        position = end;
        return start == next ? Collections.emptyList() : items.subList(start, next);
    }
}
