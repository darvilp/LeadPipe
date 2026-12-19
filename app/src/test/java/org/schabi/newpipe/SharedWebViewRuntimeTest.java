package org.schabi.newpipe;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.schabi.newpipe.SharedWebViewRuntime.normalizeUserAgent;

public class SharedWebViewRuntimeTest {
    @Test
    public void oldTabletKeepsItsEngineVersionAndGetsOneMobileMarker() {
        final String engine = "Mozilla/5.0 (Linux; Android 9; TV; wv) Chrome/66.0.3359.158 Safari/537.36";
        final String mobile = "Mozilla/5.0 (Linux; Android 9; TV) Chrome/66.0.3359.158 Mobile Safari/537.36";
        assertEquals(mobile, normalizeUserAgent(engine));
        assertEquals(mobile, normalizeUserAgent(mobile));
    }

    @Test
    public void leaveExistingMobileAndUnrecognizedFormatsIntact() {
        final String mobile = "Chrome/130.0 Mobile/15E148 Safari/537.36";
        assertEquals(mobile, normalizeUserAgent(mobile));
        assertEquals("Custom/1.0", normalizeUserAgent("Custom/1.0"));
    }
}
