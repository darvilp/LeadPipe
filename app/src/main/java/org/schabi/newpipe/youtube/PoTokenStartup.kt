package org.schabi.newpipe.youtube

import org.schabi.newpipe.extractor.exceptions.AntiBotException
import org.schabi.newpipe.extractor.services.youtube.sabr.exception.SabrProtocolException
import org.schabi.newpipe.ktx.isNetworkRelated
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor

/** A single warm-up shared by playback requests. Never wait for WebView work under the lock. */
internal class PoTokenStartup<T : Any>(
    private val executor: Executor,
    private val initialize: () -> T,
    private val generation: (T) -> Long,
    private val expired: (T) -> Boolean,
    private val close: (T) -> Unit,
) {
    private var current: CompletableFuture<T>? = null

    @Synchronized
    fun warmUp(): CompletableFuture<T> {
        // Only replace a failure that predates this call. Even an immediately failing new
        // attempt is delivered to its callers, without retrying DNS or protocol errors in a loop.
        current?.let { if (!it.isCompletedExceptionally) return it }
        return CompletableFuture.supplyAsync({ initialize() }, executor).also { current = it }
    }

    fun get(): T {
        while (true) {
            val attempt = warmUp()
            val state = try {
                attempt.get()
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw SabrProtocolException("Global PO token initialization interrupted", e)
            } catch (e: ExecutionException) {
                throw initializationError(e.cause ?: e, "Global PO token initialization failed")
            }
            synchronized(this) {
                if (current === attempt) {
                    if (!expired(state)) return state
                    current = null
                    close(state)
                }
            }
            // A login change or renewal superseded this result while we waited.
        }
    }

    fun invalidate(rejectedGeneration: Long? = null) {
        val old = synchronized(this) {
            val attempt = current ?: return
            if (rejectedGeneration != null) {
                if (!attempt.isDone || attempt.isCompletedExceptionally) return
                if (generation(attempt.join()) != rejectedGeneration) return
            }
            current = null
            attempt
        }
        // A login/logout may precede the end of warm-up. Dispose that account's session
        // when it arrives, without blocking the caller or cancelling the WebView worker.
        old.thenAccept { close(it) }
        warmUp()
    }
}

internal fun initializationError(cause: Throwable, message: String): Throwable = when {
    cause is AntiBotException || cause.isNetworkRelated || cause is SabrProtocolException -> cause
    else -> SabrProtocolException("$message: ${cause.message}", cause)
}
