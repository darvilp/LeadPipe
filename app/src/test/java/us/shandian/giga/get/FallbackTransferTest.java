package us.shandian.giga.get;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class FallbackTransferTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();
    private final Queue<Response> responses = new ArrayDeque<>();
    private final List<Long> rangeStarts = new ArrayList<>();
    private File file;
    private boolean finished;
    private Exception error;

    private final DownloadMission mission = new DownloadMission(
            new String[]{"video", "audio"}, null, 'v', null, null) {
        @Override
        HttpURLConnection openConnection(boolean head, long start, long end) throws IOException {
            rangeStarts.add(start);
            if (responses.isEmpty()) {
                throw new IOException();
            }
            return responses.remove();
        }

        @Override void establishConnection(int thread, HttpURLConnection connection) { }
        @Override void notifyFinished() { finished = true; }
        @Override void notifyError(Exception failure) { error = failure; }
    };

    @Before
    public void setUp() throws IOException {
        // Keep the reserved prefix and previously downloaded video intact on every retry.
        file = temporary.newFile();
        Files.writeString(file.toPath(), "_videoab");
        mission.storage = new StoredFileHelper(null, "test", null, "test");
        mission.storage.ioFile = file;
        mission.storage.source = file.toURI().toString();
        mission.current = 1;
        mission.offsets = new long[]{1, 6};
        mission.fallbackResumeOffset = 2;
        mission.length = 5;
        mission.done = 7;
        mission.running = true;
        mission.maxRetry = 0;
    }

    @Test
    public void ignoredRangeRestartsOnlyTheCurrentResource() throws IOException {
        responses.add(new Response(200, "12345", 5));
        runAndCheck("12345");
        assertEquals(List.of(2L), rangeStarts);
    }

    @Test
    public void partialResponseContinuesFromSavedPosition() throws IOException {
        responses.add(new Response(206, "cde", 3));
        runAndCheck("abcde");
    }

    @Test
    public void unknownLengthRestartsAndTruncatesStaleBytes() throws IOException {
        mission.unknownLength = true;
        mission.length = 2;
        responses.add(new Response(200, "x", -1));
        runAndCheck("x");
        assertEquals(List.of(-1L), rangeStarts);
    }

    @Test
    public void unsatisfiableRangeRetriesFromScratchWithoutUsingRetryBudget() throws IOException {
        final Response rejected = new Response(416, "", 0);
        responses.add(rejected);
        responses.add(new Response(200, "12345", 5));
        runAndCheck("12345");
        assertTrue(rejected.disconnected);
        assertEquals(List.of(2L, -1L), rangeStarts);
    }

    @Test
    public void prematureEndDoesNotReportSuccess() throws IOException {
        responses.add(new Response(206, "c", 3));
        new DownloadRunnableFallback(mission).run();
        assertTrue(error instanceof EOFException);
        assertFalse(finished);
        assertEquals(3, mission.fallbackResumeOffset);
    }

    @Test
    public void retryAfterPartialReadKeepsTheBytesAlreadyWritten() throws IOException {
        mission.maxRetry = 1;
        responses.add(new Response(206, "c", 3));
        responses.add(new Response(206, "de", 2));
        runAndCheck("abcde");
        assertEquals(List.of(2L, 3L), rangeStarts);
    }

    @Test
    public void mismatchedRangeLeavesTheFileAlone() throws IOException {
        responses.add(new Response(206, "bcde", 4));
        new DownloadRunnableFallback(mission).run();
        assertTrue(error instanceof IOException);
        assertFalse(finished);
        assertEquals("_videoab", Files.readString(file.toPath()));
        assertEquals(2, mission.fallbackResumeOffset);
    }

    @Test
    public void connectionFailurePreservesTheOriginalExceptionAndPosition() {
        mission.maxRetry = 1;
        new DownloadRunnableFallback(mission).run();
        assertEquals(IOException.class, error.getClass());
        assertEquals(List.of(2L, 2L), rangeStarts);
        assertEquals(2, mission.fallbackResumeOffset);
        assertFalse(finished);
    }

    private void runAndCheck(String audio) throws IOException {
        new DownloadRunnableFallback(mission).run();
        assertNull(error);
        assertTrue(finished);
        assertEquals("_video" + audio, Files.readString(file.toPath()));
        assertEquals(5 + audio.length(), mission.done);
        assertEquals(audio.length(), mission.length);
    }

    private static final class Response extends HttpURLConnection {
        private final byte[] body;
        private final int length;
        private boolean disconnected;

        Response(int status, String body, int length) throws IOException {
            super(new URL("https://example.org/audio"));
            responseCode = status;
            this.body = body.getBytes(UTF_8);
            this.length = length;
        }

        @Override public int getResponseCode() { return responseCode; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(body); }
        @Override public String getHeaderField(String name) {
            if ("Content-Range".equalsIgnoreCase(name) && responseCode == 206) {
                return "bytes " + (5 - length) + "-4/5";
            }
            return "Content-Length".equalsIgnoreCase(name) ? Integer.toString(length) : null;
        }
        @Override public void disconnect() { disconnected = true; }
        @Override public void connect() { }
        @Override public boolean usingProxy() { return false; }
    }
}
