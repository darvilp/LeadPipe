package org.schabi.newpipe.player.mediabrowser

import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException

internal val ID_AUTHORITY: String get() = BuildConfig.APPLICATION_ID
internal val ID_ROOT: String get() = "//$ID_AUTHORITY"
internal const val ID_BOOKMARKS = "playlists"
internal const val ID_MUSIC = "music"
internal const val ID_SUGGESTED = "suggested"
internal const val ID_SUBSCRIPTIONS = "subscriptions"
internal const val ID_HISTORY = "history"
internal const val ID_INFO_ITEM = "item"

internal const val ID_LOCAL = "local"
internal const val ID_REMOTE = "remote"
internal const val ID_PLAY_ALL = "all"
internal val ID_RESUME_MUSIC: String get() = "$ID_ROOT/$ID_MUSIC/resume"
internal val ID_ALL_MUSIC: String get() = "$ID_ROOT/$ID_MUSIC/$ID_PLAY_ALL"
internal val ID_ARTISTS: String get() = "$ID_ROOT/$ID_MUSIC/artists/"
internal const val ID_URL = "url"
internal const val ID_STREAM = "stream"
internal const val ID_PLAYLIST = "playlist"
internal const val ID_CHANNEL = "channel"

internal fun parseError(mediaId: String): ContentNotAvailableException {
    return ContentNotAvailableException("Failed to parse media ID $mediaId")
}
