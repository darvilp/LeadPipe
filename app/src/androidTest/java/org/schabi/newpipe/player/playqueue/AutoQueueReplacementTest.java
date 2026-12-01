package org.schabi.newpipe.player.playqueue;

import org.junit.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;
import org.schabi.newpipe.player.playqueue.events.PlayQueueEvent;
import org.schabi.newpipe.player.playqueue.events.PlayQueueEventType;
import org.schabi.newpipe.player.playqueue.events.RemoveEvent;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import io.reactivex.rxjava3.subscribers.TestSubscriber;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;

public class AutoQueueReplacementTest {
    private final PlayQueue queue = new SinglePlayQueue(
            new StreamInfoItem(0, "first", "First", StreamType.VIDEO_STREAM));
    private final PlayerMediaItem suggestion = new PlayerMediaItem.Builder().url("suggestion").build();
    private final PlayerMediaItem choice = new PlayerMediaItem.Builder().url("choice").build();

    @Test
    public void replacedSuggestionStaysRemovedAfterUnshuffle() {
        final PlayerMediaItem first = queue.getItem();
        queue.shuffle();
        queue.appendAutoQueued(Collections.singletonList(suggestion));
        queue.setRecovery(1, 5000);
        queue.append(choice);

        assertFalse(queue.previous());
        queue.unshuffle();
        assertEquals(Arrays.asList(first, choice), queue.getStreams());
        assertSame(first, queue.getItem());
        assertEquals(PlayQueue.RECOVERY_UNSET, queue.getRecoveryPosition(suggestion));
    }

    @Test
    public void listenersSeeRemovalBeforeReplacementIsAppended() {
        queue.init();
        final TestSubscriber<PlayQueueEvent> events = queue.getBroadcastReceiver().test();
        queue.appendAutoQueued(Collections.singletonList(suggestion));
        queue.append(choice);
        queue.dispose();

        events.awaitDone(5, TimeUnit.SECONDS).assertComplete().assertValueCount(4);
        assertEquals(PlayQueueEventType.INIT, events.values().get(0).type());
        assertEquals(PlayQueueEventType.APPEND, events.values().get(1).type());
        final RemoveEvent removal = (RemoveEvent) events.values().get(2);
        assertEquals(1, removal.getRemoveIndex());
        assertEquals(0, removal.getQueueIndex());
        assertEquals(PlayQueueEventType.APPEND, events.values().get(3).type());
    }

    @Test
    public void manualEnqueueKeepsCurrentlyPlayingSuggestion() {
        queue.appendAutoQueued(Collections.singletonList(suggestion));
        queue.setIndex(1);
        queue.append(choice);

        assertSame(suggestion, queue.getItem());
        assertSame(choice, queue.getItem(2));
    }

    @Test
    public void manualEnqueueKeepsSuggestionThatHasAlreadyPlayed() {
        queue.appendAutoQueued(Collections.singletonList(suggestion));
        queue.setIndex(1);
        queue.setIndex(0);
        queue.append(choice);

        assertSame(suggestion, queue.getItem(1));
        assertSame(choice, queue.getItem(2));
    }
}
