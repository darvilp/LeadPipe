package org.schabi.newpipe.local.feed.service

import org.schabi.newpipe.error.ErrorInfo

/** A partial refresh keeps its usable results. Failed channels remain due for retry. */
internal class FeedResultsHolder(private val collectWarnings: Boolean) {
    private var hasSuccess = false
    private val failures = mutableListOf<Throwable>()
    private val warnings = mutableListOf<Throwable>()

    val itemsErrors: List<Throwable>
        get() = if (hasSuccess) warnings else failures

    fun recordSuccess() {
        hasSuccess = true
        failures.clear()
    }

    fun recordFailure(error: Throwable) {
        if (!hasSuccess && failures.size < ErrorInfo.MAX_STACK_TRACES) failures.add(error)
    }

    fun recordWarning(error: Throwable) {
        if (collectWarnings && warnings.size < ErrorInfo.MAX_STACK_TRACES) warnings.add(error)
    }
}
