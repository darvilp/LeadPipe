package org.schabi.newpipe.info_list;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.music.MusicMode;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.NavigationHelper;

import java.util.function.Consumer;

/** The row shortcut uses the same playback path as bulk enqueue. */
public final class QuickEnqueue {
    private final Consumer<Boolean> action;

    private QuickEnqueue(final Consumer<Boolean> action) {
        this.action = action;
    }

    @Nullable
    public static QuickEnqueue actionFor(final View row, final StreamInfoItem stream) {
        return actionFor(row, stream, false);
    }

    @Nullable
    public static QuickEnqueue actionFor(final View row, final StreamInfoItem stream,
                                         final boolean musicQueue) {
        final StreamType type = stream.getStreamType();
        if (type != StreamType.VIDEO_STREAM && type != StreamType.AUDIO_STREAM
                && type != StreamType.LIVE_STREAM && type != StreamType.AUDIO_LIVE_STREAM) {
            return null;
        }
        final Context context = row.getContext();
        return new QuickEnqueue(next -> {
            // Resolve sparse entries during playback so metadata requests cannot reorder taps.
            final PlayQueue queue = musicQueue ? MusicMode.queueFor(stream)
                    : new SinglePlayQueue(stream);
            NavigationHelper.quickEnqueueOnPlayer(context, queue, next);
        });
    }

    @Nullable
    public static QuickEnqueue actionForPlaylist(final View row, final int serviceId,
                                                 final String url, final boolean musicQueue) {
        if (TextUtils.isEmpty(url)) {
            return null;
        }
        final PlaylistQuickEnqueue playlist = new PlaylistQuickEnqueue(row.getContext(),
                ExtractorHelper.getPlaylistTracks(serviceId, url), musicQueue);
        return new QuickEnqueue(playlist::enqueue);
    }

    public static QuickEnqueue actionForLocalPlaylist(final View row, final long playlistId,
                                                       final boolean musicQueue) {
        final Context context = row.getContext().getApplicationContext();
        final PlaylistQuickEnqueue playlist = new PlaylistQuickEnqueue(context,
                PlaylistQuickEnqueue.localTracks(context, playlistId), musicQueue);
        return new QuickEnqueue(playlist::enqueue);
    }

    public void enqueue() {
        action.accept(false);
    }

    public void enqueueNext() {
        action.accept(true);
    }

    public static void bind(final View row, @Nullable final QuickEnqueue action) {
        final View button = row.findViewById(R.id.itemQuickEnqueue);
        if (button == null) {
            return;
        }
        button.setOnClickListener(action == null ? null : view -> action.enqueue());
        button.setOnLongClickListener(action == null ? null : view -> {
            action.enqueueNext();
            return true;
        });
        button.setLongClickable(action != null);
        button.setVisibility(action == null ? View.GONE : View.VISIBLE);
        if (action == null) {
            ViewCompat.removeAccessibilityAction(button,
                    AccessibilityActionCompat.ACTION_LONG_CLICK.getId());
        } else {
            ViewCompat.replaceAccessibilityAction(button, AccessibilityActionCompat.ACTION_LONG_CLICK,
                    row.getContext().getString(R.string.enqueue_next_stream),
                    (view, arguments) -> view.performLongClick());
        }
    }
}
