package us.shandian.giga.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.Context;
import android.content.ContextWrapper;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.schabi.newpipe.streams.io.StoredFileHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.ObjectOutputStream;

import us.shandian.giga.get.DownloadMission;
import us.shandian.giga.get.sqlite.FinishedMissionStore;
import us.shandian.giga.postprocessing.Postprocessing;

@RunWith(AndroidJUnit4.class)
public class DownloadManagerRestoreTest {
    private final Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Rule public final TemporaryFolder folder = new TemporaryFolder(target.getCacheDir());
    private File pending;
    private Context context;

    @Before
    public void isolateDownloads() throws Exception {
        pending = folder.newFolder("pending");
        context = new ContextWrapper(target) {
            @Override
            public File getFilesDir() {
                return folder.getRoot();
            }

            @Override
            public File getExternalFilesDir(String type) {
                return type == null ? folder.getRoot() : pending;
            }

            @Override
            public File getDatabasePath(String name) {
                return new File(folder.getRoot(), name);
            }

            @Override
            public SQLiteDatabase openOrCreateDatabase(String name, int mode,
                    SQLiteDatabase.CursorFactory factory, DatabaseErrorHandler handler) {
                return super.openOrCreateDatabase(getDatabasePath(name).getAbsolutePath(),
                        mode, factory, handler);
            }
        };
    }

    private DownloadManager restore() {
        return new DownloadManager(context, new Handler(Looper.getMainLooper()), null, null);
    }

    private DownloadMission mission(File file, long id) throws Exception {
        String source = "https://example.org/video";
        StoredFileHelper storage = new StoredFileHelper(context, null, Uri.fromFile(file),
                DownloadManager.TAG_VIDEO);
        DownloadMission mission = new DownloadMission(new String[]{source}, storage, 'v',
                null, context);
        mission.source = source;
        mission.timestamp = id;
        mission.current = 1;
        return mission;
    }

    private File persist(DownloadMission mission) throws Exception {
        File metadata = new File(pending, Long.toString(mission.timestamp));
        try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(metadata))) {
            out.writeObject(mission);
        }
        return metadata;
    }

    @Test
    public void completedFileIsRestoredBeforeMovingToHistory() throws Exception {
        File video = folder.newFile("video.mp4");
        try (FileOutputStream out = new FileOutputStream(video)) {
            out.write(42);
        }
        DownloadMission completed = mission(video, 1);
        File metadata = persist(completed);

        assertEquals(MissionState.Finished, restore().checkForExistingMission(completed.storage));
        assertTrue(video.isFile());
        assertFalse(metadata.exists());
        try (FinishedMissionStore store = new FinishedMissionStore(context)) {
            assertEquals(1, store.loadFinishedMissions().size());
        }

        // A crash between the database commit and removal of the old checkpoint.
        persist(completed);
        assertEquals(2, restore().getIterator().getOldListSize()); // Header and one download
        assertFalse(metadata.exists());
    }

    @Test
    public void failedHistoryInsertRetainsTheCheckpoint() throws Exception {
        DownloadMission completed = mission(folder.newFile("video.mp4"), 1);
        completed.source = null; // History requires a source URL.
        File metadata = persist(completed);
        assertFalse(restore().getIterator().hasFinishedMissions());
        assertTrue(metadata.exists());
        assertTrue(completed.storage.existsAsFile());
    }

    @Test
    public void badRecordsDoNotBlockAnInterruptedDownload() throws Exception {
        DownloadMission missing = mission(folder.newFile(), 1);
        missing.storage = null;
        File missingRecord = persist(missing);
        missing.current = 0;
        missing.timestamp = 2;
        missing.errCode = DownloadMission.ERROR_PROGRESS_LOST;
        File lostRecord = persist(missing);
        File truncated = new File(pending, "3");
        assertTrue(truncated.createNewFile());
        DownloadMission invalid = mission(folder.newFile(), 4);
        invalid.storage.source = "file://bad host/invalid";
        File invalidRecord = persist(invalid);
        try (ObjectOutputStream out = new ObjectOutputStream(
                new FileOutputStream(new File(pending, "not-a-mission")))) {
            out.writeObject("unexpected record");
        }
        DownloadMission partial = mission(folder.newFile(), 5);
        partial.current = 0;
        partial.done = 15;
        File partialRecord = persist(partial);

        DownloadManager manager = restore();
        assertEquals(MissionState.Pending, manager.checkForExistingMission(partial.storage));
        DownloadMission restored = (DownloadMission) manager.getIterator().getItem(1).mission;
        assertEquals(15, restored.done);
        assertEquals(partialRecord, restored.metadata);
        assertTrue(missingRecord.isFile());
        assertTrue(lostRecord.isFile());
        assertTrue(invalidRecord.isFile());
        assertTrue(truncated.isFile());
    }

    @Test
    public void missingDestinationsCanReturnWithoutLosingProgressOrHistory() throws Exception {
        File file = folder.newFile("moved.mp4");
        DownloadMission completed = mission(file, 1);
        File metadata = persist(completed);
        DownloadMission partial = mission(new File(folder.getRoot(), "partial.mp4"), 2);
        partial.current = 0;
        partial.done = 35;
        partial.sabrStarted = true;
        File checkpoint = persist(partial);
        File moved = new File(folder.getRoot(), "elsewhere.mp4");
        assertTrue(file.renameTo(moved));

        DownloadManager manager = restore();
        assertEquals(MissionState.None, manager.checkForExistingMission(completed.storage));
        assertTrue(metadata.exists());
        assertTrue(checkpoint.exists());
        assertFalse(file.exists());
        assertFalse(partial.storage.existsAsFile());
        DownloadMission restored = (DownloadMission) manager.getIterator().getItem(1).mission;
        assertFalse(restored.enqueued);
        manager.startAllMissions();
        assertFalse(restored.enqueued);
        assertEquals(35, restored.done);
        assertTrue(restored.sabrStarted);

        assertTrue(moved.renameTo(file));
        assertTrue(partial.storage.ioFile.createNewFile());
        DownloadManager second = restore();
        assertFalse(metadata.exists());
        assertTrue(second.getIterator().hasFinishedMissions());
        assertTrue(((DownloadMission) second.getIterator().getItem(1).mission).enqueued);

        assertTrue(file.renameTo(moved));
        assertFalse(restore().getIterator().hasFinishedMissions());
        assertTrue(moved.renameTo(file));
        assertTrue(restore().getIterator().hasFinishedMissions());
    }

    @Test
    public void revokedDocumentAccessDoesNotCreateAReplacementOrEraseHistory() throws Exception {
        context = new ContextWrapper(context) {
            @Override
            public ContentResolver getContentResolver() {
                throw new SecurityException("Document permission revoked");
            }
        };
        DownloadMission document = mission(folder.newFile(), 1);
        document.storage.source = "content://unavailable.documents/document/42";
        File completed = persist(document);
        document.timestamp = 2;
        document.current = 0;
        File interrupted = persist(document);
        try (FinishedMissionStore store = new FinishedMissionStore(context)) {
            store.getWritableDatabase().execSQL("INSERT INTO finished_missions "
                    + "(path, url, bytes_downloaded, timestamp, kind) VALUES (?, ?, 42, 9, 'v')",
                    new Object[]{document.storage.source, document.source});
            DownloadManager manager = restore();
            assertFalse(manager.getIterator().hasFinishedMissions());
            DownloadMission restored = (DownloadMission) manager.getIterator().getItem(1).mission;
            assertTrue(restored.hasInvalidStorage());
            assertFalse(restored.enqueued);
            assertEquals(document.storage.srcName, restored.storage.getName());
            assertTrue(completed.exists());
            assertTrue(interrupted.exists());
            assertEquals(1, store.loadFinishedMissions().size());
        }
    }

    @Test
    public void temporaryOutputsStayOutOfHistory() throws Exception {
        File file = folder.newFile("part.tmp");
        File record = persist(mission(file, 1));
        assertFalse(restore().getIterator().hasFinishedMissions());
        assertTrue(file.isFile());
        assertFalse(record.exists());
    }

    @Test
    public void interruptedPostprocessingDoesNotDeleteTheOutput() throws Exception {
        File file = folder.newFile("output.mp4");
        DownloadMission mission = mission(file, 1);
        mission.psAlgorithm = Postprocessing.getAlgorithm(
                Postprocessing.ALGORITHM_MP4_FROM_DASH_MUXER, new String[0]);
        mission.psState = 1;
        File metadata = persist(mission);

        DownloadMission restored = (DownloadMission) restore().getIterator().getItem(1).mission;
        assertEquals(DownloadMission.ERROR_POSTPROCESSING_STOPPED, restored.errCode);
        assertTrue(restored.hasInvalidStorage());
        assertTrue(file.exists());
        assertTrue(metadata.exists());
    }
}
