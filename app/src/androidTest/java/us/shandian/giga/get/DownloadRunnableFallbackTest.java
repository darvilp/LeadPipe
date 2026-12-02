package us.shandian.giga.get;

import static java.net.HttpURLConnection.HTTP_OK;
import static java.net.HttpURLConnection.HTTP_PARTIAL;
import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;

@RunWith(AndroidJUnit4.class)
public class DownloadRunnableFallbackTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder(context.getCacheDir());

    @Test
    public void fullResponseReplacesThePartialResource() throws IOException {
        assertResume(HTTP_OK, "abcdef", 6, false, "abcdef");
    }

    @Test
    public void partialResponseKeepsTheDownloadedPrefix() throws IOException {
        assertResume(HTTP_PARTIAL, "def", 3, false, "abcdef");
    }

    @Test
    public void unknownLengthRestartTruncatesTheOldResource() throws IOException {
        assertResume(HTTP_OK, "xy", -1, true, "xy");
    }

    @Test
    public void partialResponseWithoutContentLengthStillContinuesAtTheRequestedOffset()
            throws IOException {
        assertResume(HTTP_PARTIAL, "def", -1, false, "abcdef");
    }

    private void assertResume(final int status, final String body, final long contentLength,
                              final boolean wasUnknownLength, final String expectedResource)
            throws IOException {
        final File file = temporaryFolder.newFile();
        final String reserved = "__";
        final String firstResource = "first";
        final String partial = "abc";
        final StoredFileHelper storage = new StoredFileHelper(context, null, Uri.fromFile(file), null);
        final HttpURLConnection response = new HttpURLConnection(new URL("https://example.org/media")) {
            @Override public int getResponseCode() { return status; }
            @Override public long getContentLengthLong() { return contentLength; }
            @Override public InputStream getInputStream() {
                return new ByteArrayInputStream(body.getBytes(US_ASCII));
            }
            @Override public void connect() { }
            @Override public void disconnect() { }
            @Override public boolean usingProxy() { return false; }
        };
        final DownloadMission mission = new DownloadMission(
                new String[]{"first", "second"}, storage, 'v', null, context) {
            @Override HttpURLConnection openConnection(boolean head, long rangeStart, long rangeEnd) {
                assertEquals(wasUnknownLength ? -1 : partial.length(), rangeStart);
                return response;
            }
            @Override void notifyFinished() { running = false; }
        };
        mission.offsets[0] = reserved.length();
        mission.offsets[1] = reserved.length() + firstResource.length();
        mission.current = 1;
        mission.done = firstResource.length() + partial.length();
        mission.unknownLength = wasUnknownLength;
        mission.length = wasUnknownLength ? partial.length() : 6;
        mission.fallbackResumeOffset = partial.length();
        mission.running = true;

        try (RandomAccessFile output = new RandomAccessFile(file, "rw")) {
            output.writeBytes(reserved + firstResource + partial);
            new DownloadRunnableFallback(mission).run();
            final byte[] actual = new byte[(int) output.length()];
            output.seek(0);
            output.readFully(actual);
            assertArrayEquals((reserved + firstResource + expectedResource).getBytes(US_ASCII), actual);
        }
        assertEquals(firstResource.length() + expectedResource.length(), mission.done);
        assertEquals(expectedResource.length(), mission.length);
        assertFalse("Download did not finish", mission.running);
    }
}
