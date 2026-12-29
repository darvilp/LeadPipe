package org.schabi.newpipe.player.seekbarpreview;

import static org.schabi.newpipe.player.seekbarpreview.SeekbarPreviewThumbnailHelper.SeekbarPreviewThumbnailType;
import static org.schabi.newpipe.player.seekbarpreview.SeekbarPreviewThumbnailHelper.getSeekbarPreviewThumbnailType;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.util.Log;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.MainThread;

import com.squareup.picasso.MemoryPolicy;

import org.schabi.newpipe.extractor.stream.Frameset;
import org.schabi.newpipe.util.PicassoHelper;

import java.util.Comparator;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/** Loads at most one storyboard page at a time. All cache and view state lives on the UI thread. */
@MainThread
public final class SeekbarPreviewThumbnailHolder {
    private static final String TAG = "SeekbarPrevThumbHolder";

    interface PageLoader {
        Bitmap load(String url) throws Exception;
    }

    private final PageLoader loader;
    private final LruCache<Integer, Bitmap> pages;
    private Frameset frames;
    private int framesPerPage;
    private Disposable loading;
    private ImageView target;
    private int wantedFrame;
    private int wantedWidth;
    private int renderedFrame = -1;
    private int renderedWidth;
    private Bitmap rendered;

    public SeekbarPreviewThumbnailHolder() {
        this((int) Math.min(16L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 16),
                url -> PicassoHelper.loadSeekbarThumbnailPreview(url)
                        .memoryPolicy(MemoryPolicy.NO_STORE).get());
    }

    SeekbarPreviewThumbnailHolder(final int maxBytes, final PageLoader loader) {
        this.loader = loader;
        pages = new LruCache<Integer, Bitmap>(maxBytes) {
            @Override
            protected int sizeOf(final Integer page, final Bitmap value) {
                return value.getAllocationByteCount();
            }
        };
    }

    public void resetFrom(final Context context, final List<Frameset> framesets) {
        final int quality = getSeekbarPreviewThumbnailType(context);
        final Comparator<Frameset> byArea = Comparator.comparingLong(
                fs -> (long) fs.getFrameHeight() * fs.getFrameWidth());
        reset(quality == SeekbarPreviewThumbnailType.NONE || framesets == null ? null
                : framesets.stream().max(quality == SeekbarPreviewThumbnailType.HIGH_QUALITY
                        ? byArea : byArea.reversed()).orElse(null));
    }

    public void reset(final Frameset next) {
        stop();
        pages.evictAll();
        rendered = null;
        frames = null;
        if (next == null || next.getUrls().isEmpty() || next.getDurationPerFrame() <= 0
                || next.getTotalCount() <= 0 || next.getFrameWidth() <= 0 || next.getFrameHeight() <= 0
                || next.getFramesPerPageX() <= 0 || next.getFramesPerPageY() <= 0) {
            return;
        }
        final long count = (long) next.getFramesPerPageX() * next.getFramesPerPageY();
        if (count <= Integer.MAX_VALUE) {
            framesPerPage = (int) count;
            frames = next;
        }
    }

    public void stop() {
        target = null;
        if (loading != null) {
            loading.dispose();
            loading = null;
        }
    }

    public void showAt(final int positionMs, final int baseWidth, final ImageView view) {
        if (frames == null) return;
        target = view;
        // Uniform timestamps allow direct lookup. An exact tie selects the earlier frame.
        final int interval = frames.getDurationPerFrame();
        final long nearest = (Math.max(0L, positionMs) + (interval - 1L) / 2) / interval;
        final long available = (long) framesPerPage * frames.getUrls().size();
        wantedFrame = (int) Math.min(nearest, Math.min(available, frames.getTotalCount()) - 1);
        wantedWidth = SeekbarPreviewThumbnailHelper.previewWidth(
                view.getContext(), baseWidth, frames.getFrameWidth());
        showLatest();
    }

    private void showLatest() {
        if (rendered != null && renderedFrame == wantedFrame && renderedWidth == wantedWidth) {
            if (!(target.getDrawable() instanceof BitmapDrawable)
                    || ((BitmapDrawable) target.getDrawable()).getBitmap() != rendered) {
                target.setImageBitmap(rendered);
            }
            return;
        }
        final int page = wantedFrame / framesPerPage;
        final Bitmap cached = pages.get(page);
        if (cached != null) {
            render(cached);
        } else {
            target.setImageDrawable(null);
            if (loading != null) return;
            final String url = frames.getUrls().get(page);
            loading = Single.fromCallable(() -> loader.load(url))
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(bitmap -> {
                        pages.put(page, bitmap);
                        loaded(page, bitmap);
                    }, error -> {
                        Log.w(TAG, "Could not load storyboard page " + page, error);
                        loaded(page, null);
                    });
        }
    }

    private void loaded(final int page, final Bitmap bitmap) {
        loading = null;
        if (page != wantedFrame / framesPerPage) {
            // The user scrubbed past this page while it was loading. Skip intervening pages.
            showLatest();
        } else if (bitmap != null) {
            render(bitmap);
        }
    }

    private void render(final Bitmap page) {
        final int width = frames.getFrameWidth();
        final int height = frames.getFrameHeight();
        if (page.getWidth() < width || page.getHeight() < height) return;

        final int index = wantedFrame % framesPerPage;
        final int columns = frames.getFramesPerPageX();
        // Some final pages are a few pixels smaller than the advertised grid.
        final int left = (int) Math.min((long) (index % columns) * width, page.getWidth() - width);
        final int top = (int) Math.min((long) (index / columns) * height, page.getHeight() - height);
        final Matrix scale = new Matrix();
        final float factor = (float) wantedWidth / width;
        scale.setScale(factor, Math.max(1f / height, factor));
        // createBitmap may return the original page. A displayed bitmap must never be recycled.
        rendered = Bitmap.createBitmap(page, left, top, width, height, scale, true);
        renderedFrame = wantedFrame;
        renderedWidth = wantedWidth;
        target.setImageBitmap(rendered);
    }
}
