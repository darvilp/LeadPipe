package us.shandian.giga.get;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import us.shandian.giga.service.DownloadManagerService;

@RunWith(AndroidJUnit4.class)
public class DownloadConnectionFailureTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder(context.getCacheDir());

    @Test
    public void fallbackWorkerRetriesAndReportsFailureToOpenConnection() throws Exception {
        final StoredFileHelper file = new StoredFileHelper(context, null,
                Uri.fromFile(temporaryFolder.newFile()), null);
        final IOException failure = new IOException("Could not open connection");
        final AtomicInteger attempts = new AtomicInteger();
        final AtomicReference<Thread> worker = new AtomicReference<>();
        final AtomicReference<Throwable> uncaught = new AtomicReference<>();
        final DownloadMission mission = new DownloadMission(
                new String[]{"https://example.org/video.mp4"}, file, 'v', null, context) {
            @Override
            HttpURLConnection openConnection(boolean head, long start, long end) throws IOException {
                worker.set(Thread.currentThread());
                Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> uncaught.set(error));
                attempts.incrementAndGet();
                throw failure;
            }
        };
        final CountDownLatch notified = new CountDownLatch(1);
        mission.mHandler = new Handler(Looper.getMainLooper(), message -> {
            if (message.what == DownloadManagerService.MESSAGE_ERROR && message.obj == mission) {
                notified.countDown();
            }
            return true;
        });
        mission.blocks = new int[0];
        mission.maxRetry = 2;
        mission.start();
        // Handoff is asynchronous and the mission releases its workers after the error.
        assertTrue("Missing download error notification", notified.await(10, TimeUnit.SECONDS));
        assertEquals(3, attempts.get());
        worker.get().join(5000);
        assertFalse("Fallback worker did not exit", worker.get().isAlive());

        assertNull("Uncaught worker failure", uncaught.get());
        assertSame(failure, mission.errObject);
        assertFalse(mission.running);
    }
}
