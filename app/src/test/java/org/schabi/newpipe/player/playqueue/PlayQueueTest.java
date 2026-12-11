package org.schabi.newpipe.player.playqueue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.schabi.newpipe.player.mediaitem.PlayerMediaItem;
import org.schabi.newpipe.player.playqueue.events.AppendEvent;
import org.schabi.newpipe.player.playqueue.events.PlayQueueEvent;
import org.schabi.newpipe.player.playqueue.events.PlayQueueEventType;

import java.util.List;

import io.reactivex.rxjava3.android.plugins.RxAndroidPlugins;
import io.reactivex.rxjava3.schedulers.Schedulers;
import io.reactivex.rxjava3.schedulers.TestScheduler;
import io.reactivex.rxjava3.subscribers.TestSubscriber;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PlayQueueTest {
    private final PlayerMediaItem first = new PlayerMediaItem.Builder().url("first").build();
    private final PlayerMediaItem suggestion = new PlayerMediaItem.Builder().url("auto").build();
    private final PlayerMediaItem chosen = new PlayerMediaItem.Builder().url("chosen").build();
    private final PlayQueue queue = new SinglePlayQueue(List.of(), 0);
    private final TestScheduler main = new TestScheduler();

    @Before
    public void setUp() {
        RxAndroidPlugins.setInitMainThreadSchedulerHandler(ignored -> Schedulers.trampoline());
        RxAndroidPlugins.setMainThreadSchedulerHandler(ignored -> main);
        queue.init();
        queue.append(first);
    }

    @After
    public void tearDown() {
        queue.dispose();
        RxAndroidPlugins.reset();
    }

    @Test
    public void replacingSuggestionAlsoRemovesItsSavedStateAndUnshuffledEntry() {
        queue.shuffle();
        queue.appendAutoQueued(List.of(suggestion));
        queue.setRecovery(1, 1234);
        queue.append(chosen);
        assertEquals(List.of(first, chosen), queue.getStreams());
        assertEquals(PlayQueue.RECOVERY_UNSET, queue.getRecoveryPosition(suggestion));
        queue.unshuffle();
        assertEquals(List.of(first, chosen), queue.getStreams());
        assertFalse(queue.previous());
    }

    @Test
    public void playingASuggestionKeepsItInTheQueue() {
        queue.appendAutoQueued(List.of(suggestion));
        queue.setIndex(1);
        queue.append(chosen);
        assertEquals(suggestion, queue.getItem());
        assertEquals(List.of(first, suggestion, chosen), queue.getStreams());
        assertTrue(queue.previous());
        assertEquals(first, queue.getItem());
    }

    @Test
    public void removingUnrelatedItemDoesNotAddAnExtraBackStep() {
        queue.append(chosen, suggestion);
        queue.setIndex(1);
        queue.remove(2);
        assertTrue(queue.previous());
        assertEquals(first, queue.getItem());
        assertFalse(queue.previous());
    }

    @Test
    public void shuffleAndUnshuffleDoNotReplayCurrentItem() {
        queue.append(chosen, suggestion);
        queue.setIndex(1);
        queue.shuffle();
        queue.unshuffle();
        assertTrue(queue.previous());
        assertEquals(first, queue.getItem());
        assertFalse(queue.previous());
    }

    @Test
    public void previousSkipsAllVisitsToARemovedItem() {
        queue.append(chosen, suggestion);
        queue.setIndex(1);
        queue.setIndex(2);
        queue.setIndex(1);
        queue.setIndex(2);
        queue.remove(1);
        assertTrue(queue.previous());
        assertEquals(first, queue.getItem());
        assertFalse(queue.previous());
    }

    @Test
    public void consecutiveAppendsKeepTheirOriginalInsertionPositions() {
        final TestSubscriber<PlayQueueEvent> events = queue.getBroadcastReceiver().test();
        queue.append(suggestion, chosen);
        queue.append(new PlayerMediaItem.Builder().build());
        main.triggerActions();
        events.assertValueCount(3)
                .assertValueAt(1, event -> event instanceof AppendEvent append
                        && append.getStartIndex() == 1 && append.getAmount() == 2)
                .assertValueAt(2, event -> event instanceof AppendEvent append
                        && append.getStartIndex() == 3 && append.getAmount() == 1);
    }

    @Test
    public void newSubscribersReceiveOnlyChangesAfterInitialization() {
        final TestSubscriber<PlayQueueEvent> events = queue.getBroadcastReceiver().test();
        queue.appendAutoQueued(List.of(suggestion));
        queue.append(chosen);
        main.triggerActions();
        events.assertValueCount(4)
                .assertValueAt(0, event -> event.type() == PlayQueueEventType.INIT)
                .assertValueAt(1, event -> event.type() == PlayQueueEventType.APPEND)
                .assertValueAt(2, event -> event.type() == PlayQueueEventType.REMOVE)
                .assertValueAt(3, event -> event.type() == PlayQueueEventType.APPEND);
    }
}
