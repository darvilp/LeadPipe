package org.schabi.newpipe.database;

import static org.schabi.newpipe.database.Migrations.DB_VER_6;
import static org.schabi.newpipe.database.Migrations.DB_VER_910;

import androidx.room.Database;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;

import org.schabi.newpipe.database.artist.Artist;
import org.schabi.newpipe.database.artist.ArtistDao;
import org.schabi.newpipe.database.artist.ArtistGroup;
import org.schabi.newpipe.database.artist.ArtistMember;
import org.schabi.newpipe.database.feed.StreamNotificationHistory;
import org.schabi.newpipe.database.feed.StreamNotificationHistoryDao;
import org.schabi.newpipe.database.feed.dao.FeedDAO;
import org.schabi.newpipe.database.feed.dao.FeedGroupDAO;
import org.schabi.newpipe.database.feed.model.FeedEntity;
import org.schabi.newpipe.database.feed.model.FeedGroupEntity;
import org.schabi.newpipe.database.feed.model.FeedGroupSubscriptionEntity;
import org.schabi.newpipe.database.feed.model.FeedLastUpdatedEntity;
import org.schabi.newpipe.database.history.dao.SearchHistoryDAO;
import org.schabi.newpipe.database.history.dao.StreamHistoryDAO;
import org.schabi.newpipe.database.history.model.SearchHistoryEntry;
import org.schabi.newpipe.database.history.model.StreamHistoryEntity;
import org.schabi.newpipe.database.playlist.LocalMembership;
import org.schabi.newpipe.database.playlist.PlaylistFolder;
import org.schabi.newpipe.database.playlist.PlaylistFolderDao;
import org.schabi.newpipe.database.playlist.RemoteMembership;
import org.schabi.newpipe.database.playlist.dao.PlaylistDAO;
import org.schabi.newpipe.database.playlist.dao.PlaylistRemoteDAO;
import org.schabi.newpipe.database.playlist.dao.PlaylistStreamDAO;
import org.schabi.newpipe.database.playlist.model.PlaylistEntity;
import org.schabi.newpipe.database.playlist.model.PlaylistRemoteEntity;
import org.schabi.newpipe.database.playlist.model.PlaylistStreamEntity;
import org.schabi.newpipe.database.plugin.PluginServiceDAO;
import org.schabi.newpipe.database.plugin.PluginServiceEntity;
import org.schabi.newpipe.database.stream.dao.StreamDAO;
import org.schabi.newpipe.database.stream.dao.StreamStateDAO;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.database.stream.model.StreamStateEntity;
import org.schabi.newpipe.database.subscription.FeedRefreshPause;
import org.schabi.newpipe.database.subscription.SubscriptionDAO;
import org.schabi.newpipe.database.subscription.SubscriptionEntity;
import org.schabi.newpipe.database.subscription.HiddenSubscription;
import org.schabi.newpipe.database.subscription.SubscriptionMembership;
import org.schabi.newpipe.database.subscription.SubscriptionMirror;
import org.schabi.newpipe.database.subscription.SubscriptionVersion;
import org.schabi.newpipe.database.subscription.SubscriptionSyncRevision;

@TypeConverters({Converters.class})
@Database(
        entities = {
                SubscriptionEntity.class, SearchHistoryEntry.class,
                StreamEntity.class, StreamHistoryEntity.class, StreamStateEntity.class,
                PlaylistFolder.class, LocalMembership.class, RemoteMembership.class,
                PlaylistEntity.class, PlaylistStreamEntity.class, PlaylistRemoteEntity.class,
                FeedEntity.class, FeedGroupEntity.class, FeedGroupSubscriptionEntity.class,
                FeedLastUpdatedEntity.class, StreamNotificationHistory.class, PluginServiceEntity.class,
                Artist.class, ArtistGroup.class, ArtistMember.class,
                HiddenSubscription.class, SubscriptionMirror.class, SubscriptionVersion.class,
                SubscriptionMembership.class, SubscriptionSyncRevision.class, FeedRefreshPause.class
        },
        version = DB_VER_910
)
public abstract class AppDatabase extends RoomDatabase {
    public static final String DATABASE_NAME = "newpipe.db";

    public abstract ArtistDao artistDao();

    public abstract SearchHistoryDAO searchHistoryDAO();

    public abstract StreamDAO streamDAO();

    public abstract StreamHistoryDAO streamHistoryDAO();

    public abstract StreamStateDAO streamStateDAO();

    public abstract PlaylistFolderDao playlistFolderDao();

    public abstract PlaylistDAO playlistDAO();

    public abstract PlaylistStreamDAO playlistStreamDAO();

    public abstract PlaylistRemoteDAO playlistRemoteDAO();

    public abstract FeedDAO feedDAO();

    public abstract StreamNotificationHistoryDao streamNotificationHistoryDao();

    public abstract FeedGroupDAO feedGroupDAO();

    public abstract SubscriptionDAO subscriptionDAO();

    public abstract PluginServiceDAO pluginServiceDAO();
}
