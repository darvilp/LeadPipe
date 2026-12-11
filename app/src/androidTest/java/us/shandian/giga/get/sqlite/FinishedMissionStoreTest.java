package us.shandian.giga.get.sqlite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class FinishedMissionStoreTest {
    @Test
    public void upgradePreservesDownloadsThatPredateTheKindColumn() {
        try (SQLiteDatabase db = SQLiteDatabase.create(null);
             FinishedMissionStore store = new FinishedMissionStore(
                     InstrumentationRegistry.getInstrumentation().getTargetContext())) {
            db.execSQL("CREATE TABLE download_missions (url TEXT, bytes_downloaded INTEGER,"
                    + " timestamp INTEGER, location TEXT, name TEXT)");
            db.execSQL("INSERT INTO download_missions VALUES "
                    + "('https://example.org/video', 5000000000, 42, '/downloads', 'a b.mp4')");

            store.onUpgrade(db, 2, 4);

            try (Cursor cursor = db.rawQuery("SELECT path, bytes_downloaded, kind"
                    + " FROM finished_missions WHERE timestamp = 42", null)) {
                assertTrue(cursor.moveToFirst());
                assertEquals("file:///downloads/a%20b.mp4", cursor.getString(0));
                assertEquals(5000000000L, cursor.getLong(1));
                assertEquals("?", cursor.getString(2));
            }
        }
    }
}
