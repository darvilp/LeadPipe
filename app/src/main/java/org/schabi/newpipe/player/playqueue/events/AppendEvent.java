package org.schabi.newpipe.player.playqueue.events;

public class AppendEvent implements PlayQueueEvent {
    private final int startIndex;
    private final int amount;

    public AppendEvent(final int startIndex, final int amount) {
        this.startIndex = startIndex;
        this.amount = amount;
    }

    @Override
    public PlayQueueEventType type() {
        return PlayQueueEventType.APPEND;
    }

    public int getAmount() {
        return amount;
    }

    public int getStartIndex() {
        return startIndex;
    }
}
