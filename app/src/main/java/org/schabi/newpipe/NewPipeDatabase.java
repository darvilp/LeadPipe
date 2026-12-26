package org.schabi.newpipe;

import static org.schabi.newpipe.database.AppDatabase.DATABASE_NAME;
import static org.schabi.newpipe.database.Migrations.*;

import android.content.Context;
import android.database.Cursor;

import androidx.annotation.NonNull;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import org.schabi.newpipe.database.AppDatabase;

public final class NewPipeDatabase {
    private static volatile AppDatabase databaseInstance;

    private NewPipeDatabase() {
        //no instance
    }

    private static RoomDatabase.Builder<AppDatabase> builder(final Context context,
                                                               final String name) {
        return Room.databaseBuilder(context.getApplicationContext(), AppDatabase.class, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                        MIGRATION_5_6, MIGRATION_6_900, MIGRATION_7_900, MIGRATION_8_900,
                        MIGRATION_9_900, MIGRATION_900_901,
                        MIGRATION_901_902, MIGRATION_902_903, MIGRATION_903_904, MIGRATION_904_905,
                        MIGRATION_905_906, MIGRATION_906_907, MIGRATION_907_908, MIGRATION_908_909,
                        MIGRATION_909_910);
    }

    /** Migrate the private restore copy with the same Room configuration as the live DB. */
    public static void migrateBackup(final Context context, final String path) {
        // The restore only moves the main file. Never leave migrated pages in a WAL.
        final AppDatabase staged = builder(context, path)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .build();
        try (Cursor violations = staged.getOpenHelper().getWritableDatabase()
                .query("PRAGMA foreign_key_check")) {
            if (violations.moveToFirst()) {
                throw new IllegalStateException("Broken references in backup");
            }
            // Pairing grants belong to this install. A restored backup must not hide channels
            // or replay another device's removal history.
            staged.subscriptionDAO().clearSyncRules();
        } finally {
            staged.close();
        }
    }

    @NonNull
    public static AppDatabase getInstance(@NonNull final Context context) {
        AppDatabase result = databaseInstance;
        if (result == null) {
            synchronized (NewPipeDatabase.class) {
                result = databaseInstance;
                if (result == null) {
                    databaseInstance = builder(context, DATABASE_NAME).build();
                    result = databaseInstance;
                }
            }
        }

        return result;
    }

    public static void checkpoint() {
        if (databaseInstance == null) {
            throw new IllegalStateException("database is not initialized");
        }
        final Cursor c = databaseInstance.query("pragma wal_checkpoint(full)", null);
        if (c.moveToFirst() && c.getInt(0) == 1) {
            throw new RuntimeException("Checkpoint was blocked from completing");
        }
    }

    public static void close() {
        if (databaseInstance != null) {
            synchronized (NewPipeDatabase.class) {
                if (databaseInstance != null) {
                    databaseInstance.close();
                    databaseInstance = null;
                }
            }
        }
    }
}
