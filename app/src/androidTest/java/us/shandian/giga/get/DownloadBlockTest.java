package us.shandian.giga.get;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;

@RunWith(AndroidJUnit4.class)
public class DownloadBlockTest {
    private final BlockMission mission = new BlockMission();
    private File file;

    @Before
    public void setUp() throws IOException {
        file = File.createTempFile("block", ".tmp",
                InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());
        mission.storage = new StoredFileHelper(null, "block", null, "test");
        mission.storage.ioFile = file;
        mission.storage.source = file.toURI().toString();
        mission.length = 2;
        mission.maxRetry = 1;
        mission.running = true;
    }

    @After
    public void tearDown() {
        if (file != null) file.delete();
    }

    @Test
    public void emptyResponsesExhaustRetries() {
        mission.body = new byte[0];
        new DownloadRunnable(mission, 1).run();
        assertTrue(mission.error instanceof EOFException);
        assertEquals(2, mission.requests);
        assertFalse(mission.finished);
    }

    @Test
    public void extraResponseBytesCannotOverwriteAdjacentData() throws IOException {
        Files.write(file.toPath(), new byte[]{0, 0, 9});
        mission.body = new byte[]{1, 2, 3};
        new DownloadRunnable(mission, 1).run();
        assertNull(mission.error);
        assertTrue(mission.finished);
        assertEquals(2, mission.done);
        assertArrayEquals(new byte[]{1, 2, 9}, Files.readAllBytes(file.toPath()));
    }

    private static class BlockMission extends DownloadMission {
        private final Block block = new Block();
        private byte[] body;
        private int requests;
        private boolean finished;
        private Exception error;

        BlockMission() {
            super(new String[]{"video"}, null, 'v', null, null);
        }

        @Override Block acquireBlock() { return block.done < 0 ? null : block; }
        @Override void releaseBlock(int index, int done) { block.done = done; }
        @Override void notifyFinished() { finished = true; }
        @Override void notifyError(Exception e) {
            error = e;
            running = false;
        }

        @Override
        HttpURLConnection openConnection(boolean head, long start, long end) throws IOException {
            assertTrue(++requests <= maxRetry + 1);
            return new HttpURLConnection(new URL("https://example.org/video")) {
                @Override public int getResponseCode() { return HTTP_PARTIAL; }
                @Override public InputStream getInputStream() { return new ByteArrayInputStream(body); }
                @Override public void disconnect() { }
                @Override public void connect() { }
                @Override public boolean usingProxy() { return false; }
            };
        }
    }
}
