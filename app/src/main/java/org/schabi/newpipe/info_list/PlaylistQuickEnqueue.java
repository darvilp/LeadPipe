package org.schabi.newpipe.info_list;

import static org.schabi.newpipe.extractor.ListExtractor.ITEM_COUNT_INFINITE;

import android.content.Context;
import android.util.Log;
import android.widget.Toast;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.playlist.PlaylistInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.NavigationHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/** Resolves a playlist before inserting its tracks as one ordered queue batch. */
final class PlaylistQuickEnqueue {
    private static final String TAG = "PlaylistQuickEnqueue";

    private final Context context;
    private final Single<List<StreamInfoItem>> tracks;
    private final boolean musicQueue;
    private boolean loading;

    PlaylistQuickEnqueue(final Context context, final Single<List<StreamInfoItem>> tracks,
                         final boolean musicQueue) {
        this.context = context.getApplicationContext();
        this.tracks = tracks;
        this.musicQueue = musicQueue;
    }

    void enqueue(final boolean next) {
        if (loading) {
            return;
        }
        loading = true;
        Toast.makeText(context, R.string.loading_playlist_tracks, Toast.LENGTH_SHORT).show();
        tracks.subscribeOn(Schedulers.io())
                .timeout(30, TimeUnit.SECONDS)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(items -> {
                    loading = false;
                    if (items.isEmpty()) {
                        Toast.makeText(context, R.string.playlist_enqueue_empty, Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    final PlayQueue queue = new SinglePlayQueue(items, 0);
                    try {
                        NavigationHelper.quickEnqueuePlaylistOnPlayer(context,
                                musicQueue ? queue.withMusicMode() : queue, next);
                    } catch (final IllegalStateException | SecurityException error) {
                        showError(error);
                    }
                }, this::showError);
    }

    private void showError(final Throwable error) {
        loading = false;
        Log.w(TAG, "Playlist enqueue failed", error);
        Toast.makeText(context, R.string.playlist_enqueue_failed, Toast.LENGTH_SHORT).show();
    }

    static Single<List<StreamInfoItem>> remoteTracks(final int serviceId, final String url) {
        return Single.create(emitter -> {
            try {
                final PlaylistInfo playlist =
                        ExtractorHelper.getPlaylistInfo(serviceId, url, false).blockingGet();
                final List<StreamInfoItem> items = new ArrayList<>(playlist.getRelatedItems());
                // An endless mix is only a finite batch when we stop after its first page.
                if (playlist.getStreamCount() != ITEM_COUNT_INFINITE) {
                    Page next = playlist.getNextPage();
                    while (Page.isValid(next) && !emitter.isDisposed()) {
                        final InfoItemsPage<StreamInfoItem> page = ExtractorHelper
                                .getMorePlaylistItems(serviceId, playlist.getUrl(), next)
                                .blockingGet();
                        items.addAll(page.getItems());
                        next = page.getNextPage();
                    }
                }
                emitter.onSuccess(items);
            } catch (final Exception error) {
                emitter.tryOnError(error);
            }
        });
    }

    static Single<List<StreamInfoItem>> localTracks(final Context context, final long playlistId) {
        return Single.defer(() -> new LocalPlaylistManager(NewPipeDatabase.getInstance(context))
                .getPlaylistStreams(playlistId)
                .firstOrError()
                .map(entries -> entries.stream()
                        .map(entry -> entry.getStreamEntity().toStreamInfoItem())
                        .collect(Collectors.toList())));
    }
}
