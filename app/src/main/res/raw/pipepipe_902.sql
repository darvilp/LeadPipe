-- PipePipe 5.7.1, PipePipeClient 994c63ddd, app/schemas/org.schabi.newpipe.database.AppDatabase/902.json.
-- LeadPipe also has a historical 902 schema with different feed columns and no plugin_services.
-- Explicit projections keep new LeadPipe columns out of this export.

CREATE TABLE subscriptions (
    uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, service_id INTEGER NOT NULL, url TEXT, name TEXT, avatar_url TEXT, subscriber_count INTEGER, description TEXT, notification_mode INTEGER NOT NULL
);
INSERT INTO main.subscriptions
    SELECT uid, service_id, url, name, avatar_url, subscriber_count, description, notification_mode FROM leadpipe.subscriptions;
CREATE UNIQUE INDEX index_subscriptions_service_id_url ON subscriptions (service_id, url);

CREATE TABLE search_history (
    creation_date INTEGER, service_id INTEGER NOT NULL, search TEXT, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL
);
INSERT INTO main.search_history
    SELECT creation_date, service_id, search, id FROM leadpipe.search_history;
CREATE INDEX index_search_history_search ON search_history (search);

CREATE TABLE streams (
    uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, service_id INTEGER NOT NULL, url TEXT NOT NULL, title TEXT NOT NULL, stream_type TEXT NOT NULL, duration INTEGER NOT NULL, uploader TEXT NOT NULL, uploader_url TEXT, thumbnail_url TEXT, view_count INTEGER, textual_upload_date TEXT, upload_date INTEGER, is_upload_date_approximation INTEGER, is_paid INTEGER NOT NULL
);
INSERT INTO main.streams
    SELECT uid, service_id, url, title, stream_type, duration, uploader, uploader_url, thumbnail_url, view_count, textual_upload_date, upload_date, is_upload_date_approximation, is_paid FROM leadpipe.streams;
CREATE UNIQUE INDEX index_streams_service_id_url ON streams (service_id, url);

CREATE TABLE stream_history (
    stream_id INTEGER NOT NULL, access_date INTEGER NOT NULL, repeat_count INTEGER NOT NULL,
    PRIMARY KEY(stream_id, access_date),
    FOREIGN KEY(stream_id) REFERENCES streams(uid) ON UPDATE CASCADE ON DELETE CASCADE
);
INSERT INTO main.stream_history
    SELECT stream_id, access_date, repeat_count FROM leadpipe.stream_history;
CREATE INDEX index_stream_history_stream_id ON stream_history (stream_id);

CREATE TABLE stream_state (
    stream_id INTEGER NOT NULL, progress_time INTEGER NOT NULL,
    PRIMARY KEY(stream_id),
    FOREIGN KEY(stream_id) REFERENCES streams(uid) ON UPDATE CASCADE ON DELETE CASCADE
);
INSERT INTO main.stream_state
    SELECT stream_id, progress_time FROM leadpipe.stream_state;

CREATE TABLE playlists (
    uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT, thumbnail_url TEXT, display_index INTEGER NOT NULL
);
INSERT INTO main.playlists
    SELECT uid, name, thumbnail_url, display_index FROM leadpipe.playlists;
CREATE INDEX index_playlists_name ON playlists (name);

CREATE TABLE playlist_stream_join (
    playlist_id INTEGER NOT NULL, stream_id INTEGER NOT NULL, join_index INTEGER NOT NULL,
    PRIMARY KEY(playlist_id, join_index),
    FOREIGN KEY(playlist_id) REFERENCES playlists(uid) ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY(stream_id) REFERENCES streams(uid) ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED
);
INSERT INTO main.playlist_stream_join
    SELECT playlist_id, stream_id, join_index FROM leadpipe.playlist_stream_join;
CREATE UNIQUE INDEX index_playlist_stream_join_playlist_id_join_index ON playlist_stream_join (playlist_id, join_index);
CREATE INDEX index_playlist_stream_join_stream_id ON playlist_stream_join (stream_id);

CREATE TABLE remote_playlists (
    uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, service_id INTEGER NOT NULL, name TEXT, url TEXT, thumbnail_url TEXT, uploader TEXT, display_index INTEGER NOT NULL, stream_count INTEGER
);
INSERT INTO main.remote_playlists
    SELECT uid, service_id, name, url, thumbnail_url, uploader, display_index, stream_count FROM leadpipe.remote_playlists;
CREATE INDEX index_remote_playlists_name ON remote_playlists (name);
CREATE UNIQUE INDEX index_remote_playlists_service_id_url ON remote_playlists (service_id, url);

CREATE TABLE feed (
    stream_id INTEGER NOT NULL, subscription_id INTEGER NOT NULL,
    PRIMARY KEY(stream_id, subscription_id),
    FOREIGN KEY(stream_id) REFERENCES streams(uid) ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED
);
INSERT INTO main.feed
    SELECT stream_id, subscription_id FROM leadpipe.feed;
CREATE INDEX index_feed_subscription_id ON feed (subscription_id);

CREATE TABLE feed_group (
    uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, icon_id INTEGER NOT NULL, sort_order INTEGER NOT NULL
);
INSERT INTO main.feed_group
    SELECT uid, name, icon_id, sort_order FROM leadpipe.feed_group;
CREATE INDEX index_feed_group_sort_order ON feed_group (sort_order);

CREATE TABLE feed_group_subscription_join (
    group_id INTEGER NOT NULL, subscription_id INTEGER NOT NULL,
    PRIMARY KEY(group_id, subscription_id),
    FOREIGN KEY(group_id) REFERENCES feed_group(uid) ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED
);
INSERT INTO main.feed_group_subscription_join
    SELECT group_id, subscription_id FROM leadpipe.feed_group_subscription_join;
CREATE INDEX index_feed_group_subscription_join_subscription_id ON feed_group_subscription_join (subscription_id);

CREATE TABLE feed_last_updated (
    subscription_id INTEGER NOT NULL, last_updated INTEGER,
    PRIMARY KEY(subscription_id),
    FOREIGN KEY(subscription_id) REFERENCES subscriptions(uid) ON UPDATE CASCADE ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED
);
INSERT INTO main.feed_last_updated
    SELECT subscription_id, last_updated FROM leadpipe.feed_last_updated;

CREATE TABLE plugin_services (
    service_id INTEGER NOT NULL, plugin_id TEXT NOT NULL, name TEXT NOT NULL, repository_url TEXT NOT NULL,
    PRIMARY KEY(service_id)
);
INSERT INTO main.plugin_services
    SELECT service_id, plugin_id, name, repository_url FROM leadpipe.plugin_services;

CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT);
INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '41a9e2fdef19bd3f3837a5e326aa01e6');
PRAGMA main.user_version = 902;
