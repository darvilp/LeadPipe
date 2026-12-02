package org.schabi.newpipe.player.playqueue;

import android.app.Instrumentation;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;
import org.schabi.newpipe.player.playqueue.events.AppendEvent;

import io.reactivex.rxjava3.subscribers.TestSubscriber;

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
        final TestSubscriber<AppendEvent> appends = queue.getBroadcastReceiver()
                .ofType(AppendEvent.class).test();
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeInserted(final int positionStart, final int itemCount) {
                for (int i = 0; i < itemCount; i++) {
                    positions.add(positionStart + i);
                }
            }
        });
        try {
            // Queue both mutations before the main thread delivers either notification.
            instrumentation.runOnMainSync(() -> {
                queue.append(PlayerMediaItem.placeholder());
                queue.append(PlayerMediaItem.placeholder(), PlayerMediaItem.placeholder());
            });
            instrumentation.waitForIdleSync();

            // DiffUtil can dispatch both appends in a single insertion range.
            assertEquals(Arrays.asList(1, 2, 3), positions);
            appends.assertValueCount(2);
            assertEquals(1, appends.values().get(0).getStartIndex());
            assertEquals(1, appends.values().get(0).getAmount());
            assertEquals(2, appends.values().get(1).getStartIndex());
            assertEquals(2, appends.values().get(1).getAmount());
        } finally {
            appends.cancel();
            adapter.dispose();
            queue.dispose();
        }
    }
}
