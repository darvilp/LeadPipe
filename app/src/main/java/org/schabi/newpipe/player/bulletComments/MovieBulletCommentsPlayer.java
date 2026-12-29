package org.schabi.newpipe.player.bulletComments;

import android.util.Log;
import android.util.Pair;

import org.schabi.newpipe.extractor.bulletComments.BulletCommentsExtractor;
import org.schabi.newpipe.extractor.bulletComments.BulletCommentsInfoItem;
import org.schabi.newpipe.extractor.exceptions.ParsingException;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.views.BulletCommentsView;

import java.time.Duration;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class MovieBulletCommentsPlayer {
    private static final String TAG = "MovieBCPlayer";
    private static final Duration END = Duration.ofSeconds(Long.MAX_VALUE);
    public final Duration INTERVAL = Duration.ofMillis(50);

    private final BulletCommentsView bulletCommentsView;
    private int serviceId;
    private String url;
    private Disposable load;
    private BulletCommentsExtractor extractor;
    private TimedComments timed;
    private Duration lastPosition = Duration.ZERO;
    private boolean active;

    public MovieBulletCommentsPlayer(final BulletCommentsView bulletCommentsView) {
        this.bulletCommentsView = bulletCommentsView;
    }

    public void setInitialData(final int serviceId, final String url) {
        this.serviceId = serviceId;
        this.url = url;
    }

    public void init() {
        bulletCommentsView.clearComments();
        load = ExtractorHelper.getBulletCommentsInfo(serviceId, url, false)
                .map(info -> {
                    final BulletCommentsExtractor source = info.getBulletCommentsExtractor();
                    return Pair.create(source, source.isLive()
                            ? null : new TimedComments(info.getRelatedItems()));
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    extractor = result.first;
                    timed = result.second;
                    bulletCommentsView.prepareQueues(timed == null);
                    if (timed != null) {
                        timed.seek(lastPosition);
                    } else if (active && !extractor.isDisabled()) {
                        extractor.reconnect();
                    }
                }, error -> Log.e(TAG, "Loading bullet comments failed", error));
    }

    public void drawComments(final Duration drawUntilPosition) {
        if (extractor == null || extractor.isDisabled()) {
            return;
        }
        final List<BulletCommentsInfoItem> incoming;
        if (timed != null) {
            incoming = timed.takeUntil(drawUntilPosition);
        } else {
            try {
                if (!END.equals(drawUntilPosition)) {
                    extractor.setCurrentPlayPosition(drawUntilPosition.toMillis());
                }
                incoming = extractor.getLiveMessages();
            } catch (final ParsingException error) {
                throw new RuntimeException(error);
            }
        }
        bulletCommentsView.drawComments(incoming, drawUntilPosition);
        lastPosition = drawUntilPosition;
    }

    public void seek(final Duration position) {
        lastPosition = position;
        if (timed != null) {
            timed.seek(position);
        }
    }

    public void start(final Duration currentPosition) {
        active = true;
        seek(currentPosition == null ? Duration.ZERO : currentPosition);
        if (extractor != null && extractor.isLive() && !extractor.isDisabled()) {
            extractor.reconnect();
        }
        bulletCommentsView.resumeComments();
    }

    public void pause() {
        active = false;
        bulletCommentsView.pauseComments();
    }

    public void clear() {
        disconnect();
        bulletCommentsView.clearComments();
    }

    public void disconnect() {
        active = false;
        if (extractor != null && extractor.isLive()) {
            extractor.disconnect();
        }
    }

    public void release() {
        if (load != null) {
            load.dispose();
        }
        clear();
        if (extractor != null) {
            extractor.clearMappingState();
        }
    }

    /** Draw the remaining comments without replaying earlier portions of the movie. */
    public void complete(final Duration movieDuration) {
        final Duration minimum = movieDuration.minus(INTERVAL);
        if (minimum.compareTo(lastPosition) > 0) {
            seek(minimum);
        }
        drawComments(END);
    }

    public String getUrl() {
        return url;
    }
}
