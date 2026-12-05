package org.schabi.newpipe.player.playqueue.events;

public final class InsertEvent implements PlayQueueEvent {
    private final int index;
    private final int count;

    public InsertEvent(final int index) {
        this(index, 1);
    }

    public InsertEvent(final int index, final int count) {
        this.index = index;
        this.count = count;
    }

    public int getIndex() {
        return index;
    }

    public int getCount() {
        return count;
    }

    @Override
    public PlayQueueEventType type() {
        return PlayQueueEventType.INSERT;
    }
}
