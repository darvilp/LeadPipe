package org.schabi.newpipe.database;

import android.database.Cursor;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import org.schabi.newpipe.MainActivity;

public final class Migrations {

    /////////////////////////////////////////////////////////////////////////////
    //  Test new migrations manually by importing a database from daily usage  //
    //  and checking if the migration works (Use the Database Inspector        //
    //  https://developer.android.com/studio/inspect/database).                //
    //  If you add a migration point it out in the pull request, so that       //
    //  others remember to test it themselves.                                 //
    /////////////////////////////////////////////////////////////////////////////

    public static final int DB_VER_1 = 1;
    public static final int DB_VER_2 = 2;
    public static final int DB_VER_3 = 3;
    public static final int DB_VER_4 = 4;
    public static final int DB_VER_5 = 5;
    public static final int DB_VER_6 = 6;
    public static final int DB_VER_7 = 7;
    public static final int DB_VER_8 = 8;
    public static final int DB_VER_9 = 9;
    public static final int DB_VER_900 = 900;
    public static final int DB_VER_901 = 901;
    public static final int DB_VER_902 = 902;
    public static final int DB_VER_903 = 903;
    public static final int DB_VER_904 = 904;
    public static final int DB_VER_905 = 905;
    public static final int DB_VER_906 = 906;
    public static final int DB_VER_907 = 907;

    private static final String TAG = Migrations.class.getName();
    public static final boolean DEBUG = MainActivity.DEBUG;

    public static final Migration MIGRATION_1_2 = new Migration(DB_VER_1, DB_VER_2) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            if (DEBUG) {
                Log.d(TAG, "Start migrating database");
            }
            /*
             * Unfortunately these queries must be hardcoded due to the possibility of
             * schema and names changing at a later date, thus invalidating the older migration
             * scripts if they are not hardcoded.
             * */

            // Not much we can do about this, since room doesn't create tables before migration.
            // It's either this or blasting the entire database anew.
            database.execSQL("CREATE  INDEX `index_search_history_search` "
                    + "ON `search_history` (`search`)");
            database.execSQL("CREATE TABLE IF NOT EXISTS `streams` "
                    + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`service_id` INTEGER NOT NULL, `url` TEXT, `title` TEXT, "
                    + "`stream_type` TEXT, `duration` INTEGER, `uploader` TEXT, "
                    + "`thumbnail_url` TEXT)");
            database.execSQL("CREATE UNIQUE INDEX `index_streams_service_id_url` "
                    + "ON `streams` (`service_id`, `url`)");
            database.execSQL("CREATE TABLE IF NOT EXISTS `stream_history` "
                    + "(`stream_id` INTEGER NOT NULL, `access_date` INTEGER NOT NULL, "
                    + "`repeat_count` INTEGER NOT NULL, PRIMARY KEY(`stream_id`, `access_date`), "
                    + "FOREIGN KEY(`stream_id`) REFERENCES `streams`(`uid`) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE )");
            database.execSQL("CREATE  INDEX `index_stream_history_stream_id` "
                    + "ON `stream_history` (`stream_id`)");
            database.execSQL("CREATE TABLE IF NOT EXISTS `stream_state` "
                    + "(`stream_id` INTEGER NOT NULL, `progress_time` INTEGER NOT NULL, "
                    + "PRIMARY KEY(`stream_id`), FOREIGN KEY(`stream_id`) "
                    + "REFERENCES `streams`(`uid`) ON UPDATE CASCADE ON DELETE CASCADE )");
            database.execSQL("CREATE TABLE IF NOT EXISTS `playlists` "
                    + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`name` TEXT, `thumbnail_url` TEXT)");
            database.execSQL("CREATE  INDEX `index_playlists_name` ON `playlists` (`name`)");
            database.execSQL("CREATE TABLE IF NOT EXISTS `playlist_stream_join` "
                    + "(`playlist_id` INTEGER NOT NULL, `stream_id` INTEGER NOT NULL, "
                    + "`join_index` INTEGER NOT NULL, PRIMARY KEY(`playlist_id`, `join_index`), "
                    + "FOREIGN KEY(`playlist_id`) REFERENCES `playlists`(`uid`) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED, "
                    + "FOREIGN KEY(`stream_id`) REFERENCES `streams`(`uid`) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED)");
            database.execSQL("CREATE UNIQUE INDEX "
                    + "`index_playlist_stream_join_playlist_id_join_index` "
                    + "ON `playlist_stream_join` (`playlist_id`, `join_index`)");
            database.execSQL("CREATE  INDEX `index_playlist_stream_join_stream_id` "
                    + "ON `playlist_stream_join` (`stream_id`)");
            database.execSQL("CREATE TABLE IF NOT EXISTS `remote_playlists` "
                    + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`service_id` INTEGER NOT NULL, `name` TEXT, `url` TEXT, "
                    + "`thumbnail_url` TEXT, `uploader` TEXT, `stream_count` INTEGER)");
            database.execSQL("CREATE  INDEX `index_remote_playlists_name` "
                    + "ON `remote_playlists` (`name`)");
            database.execSQL("CREATE UNIQUE INDEX `index_remote_playlists_service_id_url` "
                    + "ON `remote_playlists` (`service_id`, `url`)");

            // Populate streams table with existing entries in watch history
            // Latest data first, thus ignoring older entries with the same indices
            database.execSQL("INSERT OR IGNORE INTO streams (service_id, url, title, "
                    + "stream_type, duration, uploader, thumbnail_url) "

                    + "SELECT service_id, url, title, 'VIDEO_STREAM', duration, "
                    + "uploader, thumbnail_url "

                    + "FROM watch_history "
                    + "ORDER BY creation_date DESC");

            // Once the streams have PKs, join them with the normalized history table
            // and populate it with the remaining data from watch history
            database.execSQL("INSERT INTO stream_history (stream_id, access_date, repeat_count)"
                    + "SELECT uid, creation_date, 1 "
                    + "FROM watch_history INNER JOIN streams "
                    + "ON watch_history.service_id == streams.service_id "
                    + "AND watch_history.url == streams.url "
                    + "ORDER BY creation_date DESC");

            database.execSQL("DROP TABLE IF EXISTS watch_history");

            if (DEBUG) {
                Log.d(TAG, "Stop migrating database");
            }
        }
    };

    public static final Migration MIGRATION_2_3 = new Migration(DB_VER_2, DB_VER_3) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // Add NOT NULLs and new fields
            database.execSQL("CREATE TABLE IF NOT EXISTS streams_new "
                    + "(uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "service_id INTEGER NOT NULL, url TEXT NOT NULL, title TEXT NOT NULL, "
                    + "stream_type TEXT NOT NULL, duration INTEGER NOT NULL, "
                    + "uploader TEXT NOT NULL, thumbnail_url TEXT, view_count INTEGER, "
                    + "textual_upload_date TEXT, upload_date INTEGER, "
                    + "is_upload_date_approximation INTEGER)");

            database.execSQL("INSERT INTO streams_new (uid, service_id, url, title, stream_type, "
                    + "duration, uploader, thumbnail_url, view_count, textual_upload_date, "
                    + "upload_date, is_upload_date_approximation) "

                    + "SELECT uid, service_id, url, ifnull(title, ''), "
                    + "ifnull(stream_type, 'VIDEO_STREAM'), ifnull(duration, 0), "
                    + "ifnull(uploader, ''), ifnull(thumbnail_url, ''), NULL, NULL, NULL, NULL "

                    + "FROM streams WHERE url IS NOT NULL");

            database.execSQL("DROP TABLE streams");
            database.execSQL("ALTER TABLE streams_new RENAME TO streams");
            database.execSQL("CREATE UNIQUE INDEX index_streams_service_id_url "
                    + "ON streams (service_id, url)");

            // Tables for feed feature
            database.execSQL("CREATE TABLE IF NOT EXISTS feed "
                    + "(stream_id INTEGER NOT NULL, subscription_id INTEGER NOT NULL, "
                    + "PRIMARY KEY(stream_id, subscription_id), "
                    + "FOREIGN KEY(stream_id) REFERENCES streams(uid) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED, "
                    + "FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED)");
            database.execSQL("CREATE INDEX index_feed_subscription_id ON feed (subscription_id)");
            database.execSQL("CREATE TABLE IF NOT EXISTS feed_group "
                    + "(uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, "
                    + "icon_id INTEGER NOT NULL, sort_order INTEGER NOT NULL)");
            database.execSQL("CREATE INDEX index_feed_group_sort_order ON feed_group (sort_order)");
            database.execSQL("CREATE TABLE IF NOT EXISTS feed_group_subscription_join "
                    + "(group_id INTEGER NOT NULL, subscription_id INTEGER NOT NULL, "
                    + "PRIMARY KEY(group_id, subscription_id), "
                    + "FOREIGN KEY(group_id) REFERENCES feed_group(uid) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED, "
                    + "FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED)");
            database.execSQL("CREATE INDEX index_feed_group_subscription_join_subscription_id "
                    + "ON feed_group_subscription_join (subscription_id)");
            database.execSQL("CREATE TABLE IF NOT EXISTS feed_last_updated "
                    + "(subscription_id INTEGER NOT NULL, last_updated INTEGER, "
                    + "PRIMARY KEY(subscription_id), "
                    + "FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) "
                    + "ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED)");
        }
    };

    public static final Migration MIGRATION_3_4 = new Migration(DB_VER_3, DB_VER_4) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            database.execSQL(
                    "ALTER TABLE streams ADD COLUMN uploader_url TEXT"
            );
        }
    };

    public static final Migration MIGRATION_4_5 = new Migration(DB_VER_4, DB_VER_5) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `notification_mode` "
                    + "INTEGER NOT NULL DEFAULT 0");
        }
    };

    public static final Migration MIGRATION_5_6 = new Migration(DB_VER_5, DB_VER_6) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            try {
                database.beginTransaction();

                // Update playlists.
                // Create a temp table to initialize display_index.
                database.execSQL("CREATE TABLE `playlists_tmp` "
                        + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                        + "`name` TEXT, `thumbnail_url` TEXT,"
                        + "`display_index` INTEGER NOT NULL DEFAULT 0)");
                database.execSQL("INSERT INTO `playlists_tmp` (`uid`, `name`, `thumbnail_url`)"
                        + "SELECT `uid`, `name`, `thumbnail_url` FROM `playlists`");

                // Replace the old table.
                database.execSQL("DROP TABLE `playlists`");
                database.execSQL("ALTER TABLE `playlists_tmp` RENAME TO `playlists`");

                // Create index on the new table.
                database.execSQL("CREATE INDEX `index_playlists_name` ON `playlists` (`name`)");


                // Update remote_playlists.
                // Create a temp table to initialize display_index.
                database.execSQL("CREATE TABLE `remote_playlists_tmp` "
                        + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                        + "`service_id` INTEGER NOT NULL, `name` TEXT, `url` TEXT, "
                        + "`thumbnail_url` TEXT, `uploader` TEXT, "
                        + "`display_index` INTEGER NOT NULL DEFAULT 0,"
                        + "`stream_count` INTEGER)");
                database.execSQL("INSERT INTO `remote_playlists_tmp` (`uid`, `service_id`, "
                        + "`name`, `url`, `thumbnail_url`, `uploader`, `stream_count`)"
                        + "SELECT `uid`, `service_id`, `name`, `url`, `thumbnail_url`, `uploader`, "
                        + "`stream_count` FROM `remote_playlists`");

                // Replace the old table.
                database.execSQL("DROP TABLE `remote_playlists`");
                database.execSQL("ALTER TABLE `remote_playlists_tmp` RENAME TO `remote_playlists`");

                // Create index on the new table.
                database.execSQL("CREATE INDEX `index_remote_playlists_name` "
                        + "ON `remote_playlists` (`name`)");
                database.execSQL("CREATE UNIQUE INDEX `index_remote_playlists_service_id_url` "
                        + "ON `remote_playlists` (`service_id`, `url`)");

                database.setTransactionSuccessful();
            } finally {
                database.endTransaction();
            }
        }
    };

    public static final Migration MIGRATION_7_6 = new Migration(DB_VER_7, DB_VER_6) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // Re-create the thumbnail_url field in the playlist table
            database.execSQL("CREATE TABLE IF NOT EXISTS `playlists_new`"
                    + "(uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "name TEXT, "
                    + "display_index INTEGER NOT NULL DEFAULT 0, "
                    + "thumbnail_url TEXT)");

            database.execSQL("INSERT INTO playlists_new"
                    + " SELECT uid, name, 0, thumbnail_stream_id "
                    + " FROM playlists");

            database.execSQL("DROP TABLE playlists");
            database.execSQL("ALTER TABLE playlists_new RENAME TO playlists");
            database.execSQL("CREATE INDEX IF NOT EXISTS "
                    + "`index_playlists_name` ON `playlists` (`name`)");

            database.execSQL("CREATE TABLE `remote_playlists_tmp` "
                    + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`service_id` INTEGER NOT NULL, `name` TEXT, `url` TEXT, "
                    + "`thumbnail_url` TEXT, `uploader` TEXT, "
                    + "`display_index` INTEGER NOT NULL DEFAULT 0,"
                    + "`stream_count` INTEGER)");
            database.execSQL("INSERT INTO `remote_playlists_tmp` (`uid`, `service_id`, "
                    + "`name`, `url`, `thumbnail_url`, `uploader`, `stream_count`)"
                    + "SELECT `uid`, `service_id`, `name`, `url`, `thumbnail_url`, `uploader`, "
                    + "`stream_count` FROM `remote_playlists`");

            // Replace the old table.
            database.execSQL("DROP TABLE `remote_playlists`");
            database.execSQL("ALTER TABLE `remote_playlists_tmp` RENAME TO `remote_playlists`");
            // Create index on the new table.
            database.execSQL("CREATE INDEX `index_remote_playlists_name` "
                    + "ON `remote_playlists` (`name`)");
            database.execSQL("CREATE UNIQUE INDEX `index_remote_playlists_service_id_url` "
                    + "ON `remote_playlists` (`service_id`, `url`)");
        }
    };

    public static final Migration MIGRATION_8_6 = new Migration(DB_VER_8, DB_VER_6) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // Re-create the thumbnail_url field in the playlist table
            database.execSQL("CREATE TABLE IF NOT EXISTS `playlists_new`"
                    + "(uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "name TEXT, "
                    + "display_index INTEGER NOT NULL DEFAULT 0, "
                    + "thumbnail_url TEXT)");

            database.execSQL("INSERT INTO playlists_new"
                    + " SELECT uid, name, 0, thumbnail_stream_id "
                    + " FROM playlists");

            database.execSQL("DROP TABLE playlists");
            database.execSQL("ALTER TABLE playlists_new RENAME TO playlists");
            database.execSQL("CREATE INDEX IF NOT EXISTS "
                    + "`index_playlists_name` ON `playlists` (`name`)");

            database.execSQL("CREATE TABLE `remote_playlists_tmp` "
                    + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`service_id` INTEGER NOT NULL, `name` TEXT, `url` TEXT, "
                    + "`thumbnail_url` TEXT, `uploader` TEXT, "
                    + "`display_index` INTEGER NOT NULL DEFAULT 0,"
                    + "`stream_count` INTEGER)");
            database.execSQL("INSERT INTO `remote_playlists_tmp` (`uid`, `service_id`, "
                    + "`name`, `url`, `thumbnail_url`, `uploader`, `stream_count`)"
                    + "SELECT `uid`, `service_id`, `name`, `url`, `thumbnail_url`, `uploader`, "
                    + "`stream_count` FROM `remote_playlists`");

            // Replace the old table.
            database.execSQL("DROP TABLE `remote_playlists`");
            database.execSQL("ALTER TABLE `remote_playlists_tmp` RENAME TO `remote_playlists`");
            // Create index on the new table.
            database.execSQL("CREATE INDEX `index_remote_playlists_name` "
                    + "ON `remote_playlists` (`name`)");
            database.execSQL("CREATE UNIQUE INDEX `index_remote_playlists_service_id_url` "
                    + "ON `remote_playlists` (`service_id`, `url`)");
        }
    };

    public static final Migration MIGRATION_9_6 = new Migration(DB_VER_9, DB_VER_6) {
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // Re-create the thumbnail_url field in the playlist table
            database.execSQL("CREATE TABLE IF NOT EXISTS `playlists_new`"
                    + "(uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "name TEXT, "
                    + "display_index INTEGER NOT NULL DEFAULT 0, "
                    + "thumbnail_url TEXT)");

            database.execSQL("INSERT INTO playlists_new"
                    + " SELECT uid, name, 0, thumbnail_stream_id "
                    + " FROM playlists");

            database.execSQL("DROP TABLE playlists");
            database.execSQL("ALTER TABLE playlists_new RENAME TO playlists");
            database.execSQL("CREATE INDEX IF NOT EXISTS "
                    + "`index_playlists_name` ON `playlists` (`name`)");

            database.execSQL("CREATE TABLE `remote_playlists_tmp` "
                    + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`service_id` INTEGER NOT NULL, `name` TEXT, `url` TEXT, "
                    + "`thumbnail_url` TEXT, `uploader` TEXT, "
                    + "`display_index` INTEGER NOT NULL DEFAULT 0,"
                    + "`stream_count` INTEGER)");
            database.execSQL("INSERT INTO `remote_playlists_tmp` (`uid`, `service_id`, "
                    + "`name`, `url`, `thumbnail_url`, `uploader`, `stream_count`)"
                    + "SELECT `uid`, `service_id`, `name`, `url`, `thumbnail_url`, `uploader`, "
                    + "`stream_count` FROM `remote_playlists`");

            // Replace the old table.
            database.execSQL("DROP TABLE `remote_playlists`");
            database.execSQL("ALTER TABLE `remote_playlists_tmp` RENAME TO `remote_playlists`");
            // Create index on the new table.
            database.execSQL("CREATE INDEX `index_remote_playlists_name` "
                    + "ON `remote_playlists` (`name`)");
            database.execSQL("CREATE UNIQUE INDEX `index_remote_playlists_service_id_url` "
                    + "ON `remote_playlists` (`service_id`, `url`)");
        }
    };

    public static final Migration MIGRATION_6_900 = new Migration(DB_VER_6, DB_VER_900) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            String updateSql = "UPDATE " + "streams" +
                    " SET " + "url" + " = REPLACE(" + "url" + ", '" + "https://bilibili.com" + "', '" + "https://www.bilibili.com/video" + "')" +
                    " WHERE " + "url" + " LIKE '" + "https://bilibili.com" + "/%'"; // Use LIKE to ensure it's a prefix match

            // Execute the SQL
            database.execSQL(updateSql);
        }
    };

    public static final Migration MIGRATION_9_900 = new Migration(DB_VER_9, DB_VER_900) {
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // Re-create the thumbnail_url field in the playlist table
            database.execSQL("CREATE TABLE IF NOT EXISTS `playlists_new`"
                    + "(uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "name TEXT, "
                    + "display_index INTEGER NOT NULL DEFAULT 0, "
                    + "thumbnail_url TEXT)");

            database.execSQL("INSERT INTO playlists_new"
                    + " SELECT p.uid, p.name, p.display_index, s.thumbnail_url "
                    + " FROM playlists p "
                    + " LEFT JOIN streams s ON p.thumbnail_stream_id = s.uid");

            database.execSQL("DROP TABLE playlists");
            database.execSQL("ALTER TABLE playlists_new RENAME TO playlists");
            database.execSQL("CREATE INDEX IF NOT EXISTS "
                    + "`index_playlists_name` ON `playlists` (`name`)");

            database.execSQL("CREATE TABLE `remote_playlists_tmp` "
                    + "(`uid` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`service_id` INTEGER NOT NULL, `name` TEXT, `url` TEXT, "
                    + "`thumbnail_url` TEXT, `uploader` TEXT, "
                    + "`display_index` INTEGER NOT NULL DEFAULT 0,"
                    + "`stream_count` INTEGER)");
            database.execSQL("INSERT INTO `remote_playlists_tmp` (`uid`, `service_id`, "
                    + "`name`, `url`, `thumbnail_url`, `uploader`, `stream_count`)"
                    + "SELECT `uid`, `service_id`, `name`, `url`, `thumbnail_url`, `uploader`, "
                    + "`stream_count` FROM `remote_playlists`");

            database.execSQL("DROP TABLE `remote_playlists`");
            database.execSQL("ALTER TABLE `remote_playlists_tmp` RENAME TO `remote_playlists`");
            database.execSQL("CREATE INDEX `index_remote_playlists_name` "
                    + "ON `remote_playlists` (`name`)");
            database.execSQL("CREATE UNIQUE INDEX `index_remote_playlists_service_id_url` "
                    + "ON `remote_playlists` (`service_id`, `url`)");
        }
    };

    public static final Migration MIGRATION_900_901 = new Migration(DB_VER_900, DB_VER_901) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE streams ADD COLUMN is_paid INTEGER NOT NULL DEFAULT 0");
        }
    };

    public static final Migration MIGRATION_901_902 = new Migration(DB_VER_901, DB_VER_902) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE feed_group "
                    + "ADD COLUMN content_selection INTEGER NOT NULL DEFAULT 7");
            database.execSQL("ALTER TABLE feed_group_subscription_join "
                    + "ADD COLUMN content_selection_override INTEGER DEFAULT NULL");
            database.execSQL("ALTER TABLE feed "
                    + "ADD COLUMN content_selection INTEGER NOT NULL DEFAULT 1");
            database.execSQL("UPDATE feed SET content_selection = 4 WHERE stream_id IN ("
                    + "SELECT uid FROM streams WHERE stream_type IN ("
                    + "'LIVE_STREAM', 'AUDIO_LIVE_STREAM', "
                    + "'POST_LIVE_STREAM', 'POST_LIVE_AUDIO_STREAM'))");
        }
    };

    public static final Migration MIGRATION_902_903 = new Migration(DB_VER_902, DB_VER_903) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // The All Features and upstream 902 databases have different schemas.
            // Upstream backups need the feed columns; All Features already has them.
            boolean hasContentSelection = false;
            try (Cursor columns = database.query("PRAGMA table_info(`feed_group`)")) {
                final int nameColumn = columns.getColumnIndexOrThrow("name");
                while (columns.moveToNext()) {
                    if ("content_selection".equals(columns.getString(nameColumn))) {
                        hasContentSelection = true;
                        break;
                    }
                }
            }
            if (!hasContentSelection) {
                MIGRATION_901_902.migrate(database);
            }

            database.execSQL("CREATE TABLE IF NOT EXISTS `plugin_services` ("
                    + "`service_id` INTEGER NOT NULL, `plugin_id` TEXT NOT NULL, "
                    + "`name` TEXT NOT NULL, `repository_url` TEXT NOT NULL, "
                    + "PRIMARY KEY(`service_id`))");
        }
    };

    private Migrations() {
    }

    public static final Migration MIGRATION_903_904 = new Migration(DB_VER_903, DB_VER_904) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE music_artists (service INTEGER NOT NULL, "
                    + "channel TEXT NOT NULL, name TEXT NOT NULL, "
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)");
            database.execSQL("CREATE UNIQUE INDEX index_music_artists_service_channel "
                    + "ON music_artists(service, channel)");
            database.execSQL("CREATE TABLE artist_groups (name TEXT NOT NULL, "
                    + "pinned INTEGER NOT NULL, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)");
            database.execSQL("CREATE TABLE artist_members (groupId INTEGER NOT NULL, "
                    + "artistId INTEGER NOT NULL, position INTEGER NOT NULL, "
                    + "PRIMARY KEY(groupId, artistId), "
                    + "FOREIGN KEY(groupId) REFERENCES artist_groups(id) ON DELETE CASCADE, "
                    + "FOREIGN KEY(artistId) REFERENCES music_artists(id) ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_artist_members_artistId "
                    + "ON artist_members(artistId)");
        }
    };

    public static final Migration MIGRATION_904_905 = new Migration(DB_VER_904, DB_VER_905) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE stream_notification_history ("
                    + "subscription_id INTEGER NOT NULL, stream_url TEXT NOT NULL, seen_at INTEGER, "
                    + "PRIMARY KEY(subscription_id, stream_url), "
                    + "FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_stream_notification_history_seen_at "
                    + "ON stream_notification_history(seen_at)");
            // Seed currently visible entries before any refresh can replace a partial page.
            // The first complete refresh still establishes the baseline silently.
            database.execSQL("INSERT OR IGNORE INTO stream_notification_history "
                    + "(subscription_id, stream_url, seen_at) "
                    + "SELECT f.subscription_id, s.url, ? FROM feed f "
                    + "JOIN streams s ON s.uid = f.stream_id "
                    + "JOIN subscriptions sub ON sub.uid = f.subscription_id "
                    + "WHERE sub.notification_mode = 1 AND s.url <> ''",
                    new Object[]{System.currentTimeMillis()});
        }
    };

    public static final Migration MIGRATION_905_906 = new Migration(DB_VER_905, DB_VER_906) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // The standalone sync experiment used 904 for membership instead of artists.
            // Preserve its peer ownership and revision data when importing that database.
            try (Cursor tables = database.query("SELECT 1 FROM sqlite_master "
                    + "WHERE type = 'table' AND name = 'music_artists'")) {
                if (!tables.moveToFirst()) {
                    MIGRATION_903_904.migrate(database);
                }
            }
            database.execSQL("CREATE TABLE IF NOT EXISTS subscription_memberships ("
                    + "subscription_id INTEGER NOT NULL, origin TEXT NOT NULL, "
                    + "PRIMARY KEY(subscription_id, origin), "
                    + "FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX IF NOT EXISTS index_subscription_memberships_origin "
                    + "ON subscription_memberships(origin)");
            database.execSQL("CREATE TABLE IF NOT EXISTS subscription_sync_revisions ("
                    + "origin TEXT NOT NULL PRIMARY KEY, revision INTEGER NOT NULL)");
            database.execSQL("INSERT INTO subscription_memberships (subscription_id, origin) "
                    + "SELECT uid, 'local' FROM subscriptions s WHERE NOT EXISTS "
                    + "(SELECT 1 FROM subscription_memberships m WHERE m.subscription_id = s.uid)");
        }
    };

    public static final Migration MIGRATION_906_907 = new Migration(DB_VER_906, DB_VER_907) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase database) {
            // An empty table preserves the current refresh behavior for every subscription.
            database.execSQL("CREATE TABLE IF NOT EXISTS feed_refresh_pauses ("
                    + "subscription_id INTEGER NOT NULL PRIMARY KEY, "
                    + "FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
        }
    };
}
