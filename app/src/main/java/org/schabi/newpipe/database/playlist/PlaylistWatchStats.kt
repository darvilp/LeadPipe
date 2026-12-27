package org.schabi.newpipe.database.playlist

/** Read-only projections of shared playback state. There is no separate playlist history. */
data class PlaylistWatchCount(val playlistId: Long, val finished: Int)

data class PlaylistLastView(val streamId: Long, val lastViewed: Long)
