package org.schabi.newpipe.extractor.stream;

import org.junit.Test;
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockAction;
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockCategory;
import org.schabi.newpipe.extractor.sponsorblock.SponsorBlockSegment;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class StreamSegmentsTest {
    @Test
    public void lateRequestOnlyUpdatesItsOwnStreamAndPreservesLocalEdits() {
        StreamInfo first = new StreamInfo(0, "a", "a", "first");
        StreamInfo next = new StreamInfo(0, "b", "b", "second");
        CompletableFuture<SponsorBlockSegment[]> pending = new CompletableFuture<>();
        first.attachSponsorBlock(pending);
        AtomicInteger updates = new AtomicInteger();
        first.onSponsorBlockReady(updates::incrementAndGet);
        assertEquals(0, updates.get());
        assertEquals(0, first.getSponsorBlockSegments().length);
        SponsorBlockSegment edit = new SponsorBlockSegment("local", 80, 100,
                SponsorBlockCategory.PENDING, SponsorBlockAction.SKIP, 0);
        SponsorBlockSegment intro = new SponsorBlockSegment("intro", 0, 20,
                SponsorBlockCategory.INTRO, SponsorBlockAction.SKIP, 0);
        first.addSponsorBlockSegment(edit);
        pending.complete(new SponsorBlockSegment[]{intro});
        assertArrayEquals(new SponsorBlockSegment[]{edit, intro}, first.getSponsorBlockSegments());
        assertEquals(0, next.getSponsorBlockSegments().length);
        assertEquals(1, updates.get());
        first.onSponsorBlockReady(updates::incrementAndGet);
        assertEquals(2, updates.get());
    }
}
