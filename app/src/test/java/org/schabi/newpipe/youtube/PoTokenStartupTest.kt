package org.schabi.newpipe.youtube

import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.AntiBotException
import org.schabi.newpipe.extractor.services.youtube.sabr.exception.SabrProtocolException
import org.schabi.newpipe.ktx.isNetworkRelated
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class PoTokenStartupTest {
    private val closed = mutableListOf<Long>()
    private var expires = -1L
    private fun startup(executor: Executor = Executor { it.run() }, load: () -> Long) =
        PoTokenStartup(executor, load, { it }, { it == expires }, { closed.add(it) })

    @Test fun reconnectAfterOfflineWarmup() {
        var calls = 0
        val provider = startup {
            if (++calls == 1) throw UnknownHostException()
            42L
        }
        provider.warmUp()
        assertEquals(42L, provider.get())
        assertEquals(42L, provider.get())
        assertEquals(2, calls)
    }

    @Test fun oneFreshAttemptAndNoDoubleWrapping() {
        for (error in listOf(UnknownHostException(), SocketTimeoutException(),
            AntiBotException("blocked"), IllegalArgumentException("bad response"))) {
            var calls = 0
            val provider = startup {
                calls++
                throw initializationError(error, "DOM")
            }
            provider.warmUp()
            val thrown = assertThrows(Exception::class.java) { provider.get() }
            assertEquals(2, calls)
            if (error is IllegalArgumentException) {
                assertTrue(thrown is SabrProtocolException)
                assertSame(error, thrown.cause)
            } else {
                assertSame(error, thrown)
                assertEquals(error !is AntiBotException, thrown.isNetworkRelated)
            }
        }
    }

    @Test fun simultaneousRequestsShareFailureAndNextRequestRecovers() {
        val work = LinkedBlockingQueue<Runnable>()
        var calls = 0
        val provider = startup(Executor { work.add(it) }) {
            if (++calls == 1) throw UnknownHostException()
            2L
        }
        val callers = Executors.newFixedThreadPool(4)
        try {
            fun race() = CyclicBarrier(4).let { barrier ->
                val attempts = List(barrier.parties) {
                    callers.submit(Callable {
                        barrier.await(5, TimeUnit.SECONDS)
                        provider.warmUp()
                    })
                }.map { it.get(5, TimeUnit.SECONDS) }
                assertEquals(1, work.size)
                attempts.forEach { assertSame(attempts.first(), it) }
                attempts.first()
            }

            val first = race()
            work.remove().run()
            assertTrue(first.isCompletedExceptionally)
            val fresh = race()
            assertNotSame(first, fresh)
            work.remove().run()
            assertEquals(2L, provider.get())
            assertEquals(2, calls)
        } finally {
            callers.shutdownNow()
        }
    }

    @Test fun logoutDuringWarmupDiscardsOldSessionAndWaitersUseNewOne() {
        val work = LinkedBlockingQueue<Runnable>()
        var account = 1L
        val provider = startup(Executor { work.add(it) }) { account }
        provider.warmUp()
        val waiter = java.util.concurrent.FutureTask { provider.get() }
        Thread(waiter).apply { isDaemon = true }.start()
        provider.invalidate()
        work.remove().run()
        account = 2L
        work.remove().run()
        assertEquals(listOf(1L), closed)
        assertEquals(2L, waiter.get(3, TimeUnit.SECONDS))
        assertEquals(2L, provider.get())
    }

    @Test fun lateRejectionDoesNotInvalidateRenewal() {
        var calls = 0L
        val provider = startup { ++calls }
        assertEquals(1L, provider.get())
        provider.invalidate(1L)
        provider.invalidate(1L)
        assertEquals(2L, provider.get())
        expires = 2L
        assertEquals(3L, provider.get())
        assertEquals(listOf(1L, 2L), closed)
    }
}
