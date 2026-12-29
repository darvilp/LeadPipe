package org.schabi.newpipe.local.feed

import androidx.annotation.StringRes
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.ktx.hasAssignableCause
import org.schabi.newpipe.local.feed.item.StreamItem
import org.schabi.newpipe.local.feed.service.FeedLoadService.RequestException
import java.net.UnknownHostException
import java.time.OffsetDateTime

sealed class FeedState {
    data class ProgressState(
        val currentProgress: Int = -1,
        val maxProgress: Int = -1,
        @StringRes val progressMessage: Int = 0,
        val previousContent: LoadedState? = null
    ) : FeedState()

    data class LoadedState(
        val items: List<StreamItem>,
        val oldestUpdate: OffsetDateTime? = null,
        val notLoadedCount: Long,
        val itemsErrors: List<Throwable> = emptyList()
    ) : FeedState()

    data class ErrorState(
        val error: Throwable? = null,
        val previousContent: LoadedState? = null
    ) : FeedState()
}

internal object FeedRefreshUiPolicy {
    enum class FailureAction { NONE, RETRY_CONNECTION, RETRY_SERVICE, REPORT }

    fun failureAction(errors: List<Throwable>, fullscreen: Boolean): FailureAction {
        if (errors.isEmpty()) return FailureAction.NONE

        var retry = FailureAction.RETRY_CONNECTION
        for (error in errors) {
            if (error.hasAssignableCause<UnknownHostException>()) continue
            if (!isYouTubeServerError(error)) return FailureAction.REPORT
            retry = FailureAction.RETRY_SERVICE
        }
        return if (fullscreen) FailureAction.NONE else retry
    }

    // YoutubeParsingHelper.getChannelResponse wraps a 500 as ParsingException,
    // with a stable status prefix followed by the localized server message.
    private fun isYouTubeServerError(error: Throwable): Boolean =
        error is RequestException && !error.isWarning &&
            error.message?.startsWith("${ServiceList.YouTube.serviceId}:") == true &&
            error.cause is ParsingException && error.cause?.message?.startsWith("INTERNAL\": ") == true

    fun shouldKeepContentVisible(
        displayedItemCount: Int,
        previousItemCount: Int
    ): Boolean = displayedItemCount > 0 || previousItemCount > 0

    fun isIndeterminate(currentProgress: Int, maxProgress: Int): Boolean =
        currentProgress < 0 || maxProgress <= 0
}

internal class FeedRefreshStateCache {
    private var latestLoadedState: FeedState.LoadedState? = null
    private var latestShowPlayedItems: Boolean? = null

    private var latestDisplay: FeedDisplay? = null

    fun needsSnapshot(showPlayedItems: Boolean, display: FeedDisplay = FeedDisplay()): Boolean =
        latestLoadedState == null || latestShowPlayedItems != showPlayedItems || latestDisplay != display

    fun remember(
        loadedState: FeedState.LoadedState,
        showPlayedItems: Boolean,
        display: FeedDisplay = FeedDisplay()
    ): FeedState.LoadedState {
        latestDisplay = display
        latestLoadedState = loadedState
        latestShowPlayedItems = showPlayedItems
        return loadedState
    }

    fun progress(
        currentProgress: Int,
        maxProgress: Int,
        @StringRes progressMessage: Int
    ) = FeedState.ProgressState(
        currentProgress,
        maxProgress,
        progressMessage,
        latestLoadedState
    )

    fun error(error: Throwable?) = FeedState.ErrorState(error, latestLoadedState)
}
