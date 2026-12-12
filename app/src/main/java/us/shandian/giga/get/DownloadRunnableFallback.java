package us.shandian.giga.get;

import androidx.annotation.NonNull;

import org.schabi.newpipe.streams.io.SharpStream;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.channels.ClosedByInterruptException;

import us.shandian.giga.get.DownloadMission.HttpError;
import us.shandian.giga.util.Utility;

import static us.shandian.giga.get.DownloadMission.ERROR_HTTP_AUTH;
import static us.shandian.giga.get.DownloadMission.ERROR_HTTP_FORBIDDEN;

/**
 * Single-threaded fallback mode
 */
public class DownloadRunnableFallback extends Thread {
    private final DownloadMission mMission;
    private volatile HttpURLConnection mConn;

    DownloadRunnableFallback(@NonNull DownloadMission mission) {
        mMission = mission;
    }

    @Override
    public void run() {
        int retries = 0;
        for (boolean firstAttempt = true; mMission.running; firstAttempt = false) {
            final long start = mMission.unknownLength ? 0 : mMission.fallbackResumeOffset;
            try {
                download(start, firstAttempt);
            } catch (Exception e) {
                if (!mMission.running || e instanceof ClosedByInterruptException) return;

                if (e instanceof HttpError error) {
                    if (error.statusCode == 416 && start > 0) {
                        // The saved range is no longer valid. Try once without a range.
                        mMission.fallbackResumeOffset = 0;
                        mMission.notifyProgress(-start);
                        continue;
                    }
                    if (error.statusCode == ERROR_HTTP_FORBIDDEN
                            || error.statusCode == ERROR_HTTP_AUTH) {
                        mMission.doRecover(ERROR_HTTP_FORBIDDEN);
                        return;
                    }
                }

                if (retries++ >= mMission.maxRetry) {
                    mMission.notifyError(e);
                    return;
                }
                continue;
            }

            if (mMission.running) mMission.notifyFinished();
            return;
        }
    }

    private void download(long start, boolean firstAttempt) throws IOException, HttpError {
        final HttpURLConnection connection = mMission.openConnection(
                false, start > 0 ? start : -1, -1);
        mConn = connection;
        try {
            if (firstAttempt && start == 0) {
                // Workaround for Android connection pooling.
                connection.setRequestProperty("Range", "bytes=0-");
            }
            mMission.establishConnection(1, connection);
            final int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_OK) {
                // A server may ignore Range and return the entire resource.
                start = 0;
            } else if (status == HttpURLConnection.HTTP_PARTIAL) {
                final String range = connection.getHeaderField("Content-Range");
                final String prefix = "bytes " + start + "-";
                if (range != null && !range.regionMatches(true, 0, prefix, 0, prefix.length())) {
                    throw new IOException("Unexpected Content-Range: " + range);
                }
            } else {
                throw new HttpError(status);
            }

            long totalLength = Utility.getTotalContentLength(connection);
            if (status == HttpURLConnection.HTTP_PARTIAL && totalLength < 0) {
                // Some servers omit Content-Range. Keep the prefix even for a chunked reply.
                final long responseLength = Utility.getContentLength(connection);
                if (responseLength >= 0) {
                    totalLength = start + responseLength;
                }
            }
            mMission.unknownLength = totalLength < 0;
            mMission.length = mMission.unknownLength ? start : totalLength;

            final long base = mMission.offsets[mMission.current];
            mMission.done = base - mMission.offsets[0] + start;
            mMission.fallbackResumeOffset = start;
            try (InputStream input = connection.getInputStream();
                 SharpStream output = mMission.storage.getStream()) {
                output.setLength(base + mMission.length);
                output.seek(base + start);
                final byte[] buffer = new byte[DownloadMission.BUFFER_SIZE];
                while (mMission.running) {
                    final int count = input.read(buffer);
                    if (count == -1) {
                        if (!mMission.unknownLength
                                && mMission.fallbackResumeOffset != mMission.length) {
                            throw new EOFException("Incomplete download");
                        }
                        break;
                    }
                    if (!mMission.unknownLength
                            && count > mMission.length - mMission.fallbackResumeOffset) {
                        throw new IOException("Response exceeds expected download size");
                    }
                    output.write(buffer, 0, count);
                    mMission.fallbackResumeOffset += count;
                    mMission.notifyProgress(count);
                }
            }
        } finally {
            mConn = null;
            connection.disconnect();
        }
    }

    @Override
    public void interrupt() {
        super.interrupt();
        final HttpURLConnection connection = mConn;
        if (connection != null) connection.disconnect();
    }
}
