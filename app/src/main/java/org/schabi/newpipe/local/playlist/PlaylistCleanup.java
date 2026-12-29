package org.schabi.newpipe.local.playlist;

import org.schabi.newpipe.database.LocalItem;
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class PlaylistCleanup {
    private final boolean duplicates;
    private final Set<Long> watched;
    private final String thumbnail;

    PlaylistCleanup(final boolean duplicates, final Set<Long> watched, final String thumbnail) {
        this.duplicates = duplicates;
        this.watched = watched;
        this.thumbnail = thumbnail;
    }

    List<PlaylistStreamEntry> removals(final List<? extends LocalItem> items) {
        final List<PlaylistStreamEntry> removed = new ArrayList<>();
        final Map<Long, PlaylistStreamEntry> first = new HashMap<>();
        for (final LocalItem item : items) {
            final PlaylistStreamEntry entry = (PlaylistStreamEntry) item;
            final long id = entry.getStreamId();
            if (duplicates) {
                // Keep the first occurrence in playlist order even in a sorted or reversed view.
                final PlaylistStreamEntry previous = first.putIfAbsent(id, entry);
                if (previous != null) {
                    if (previous.getJoinIndex() > entry.getJoinIndex()) {
                        first.put(id, entry);
                        removed.add(previous);
                    } else {
                        removed.add(entry);
                    }
                }
            } else if (watched.contains(id)) {
                removed.add(entry);
            }
        }
        return removed;
    }

    boolean removesThumbnail(final List<PlaylistStreamEntry> removed) {
        // Deduplication always retains one copy of the thumbnail stream.
        return !duplicates && removed.stream().anyMatch(entry ->
                Objects.equals(thumbnail, entry.getStreamEntity().getThumbnailUrl()));
    }
}
