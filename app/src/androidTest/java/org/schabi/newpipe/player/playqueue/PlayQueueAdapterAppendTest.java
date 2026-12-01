package org.schabi.newpipe.player.playqueue;

import android.app.Instrumentation;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class PlayQueueAdapterAppendTest {
    @Test
    public void consecutiveAppendsNotifyEachOriginalInsertionRange() {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final PlayQueue queue = new SinglePlayQueue(
                new StreamInfoItem(0, "first", "First", StreamType.VIDEO_STREAM));
        queue.init();
        final PlayQueueAdapter adapter = new PlayQueueAdapter(instrumentation.getTargetContext(), queue);
        final List<Integer> positions = new ArrayList<>();
        final List<Integer> counts = new ArrayList<>();
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeInserted(final int positionStart, final int itemCount) {
                positions.add(positionStart);
                counts.add(itemCount);
            }
        });
        try {
            // Queue both mutations before the main thread delivers either notification.
            instrumentation.runOnMainSync(() -> {
                queue.append(PlayerMediaItem.placeholder());
                queue.append(PlayerMediaItem.placeholder(), PlayerMediaItem.placeholder());
            });
            instrumentation.waitForIdleSync();

            assertEquals(Arrays.asList(1, 2), positions);
            assertEquals(Arrays.asList(1, 2), counts);
        } finally {
            adapter.dispose();
            queue.dispose();
        }
    }
}
