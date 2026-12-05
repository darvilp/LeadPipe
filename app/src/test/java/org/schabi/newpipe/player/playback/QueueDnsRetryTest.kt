package org.schabi.newpipe.player.playback

import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.TestScheduler
import io.reactivex.rxjava3.subjects.CompletableSubject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit.SECONDS

class QueueDnsRetryTest {
    @Test
    fun wrappedDnsFailureWaitsForNetworkRecovery() {
        val restored = CompletableSubject.create()
        val failure = ExtractionException(UnknownHostException("test.invalid"))
        var loads = 0
        val source = Single.fromCallable {
            if (++loads == 1) throw failure
            "next stream"
        }

        val playback = QueueDnsRetry.load(source) { restored }.test()
        playback.assertEmpty()
        assertEquals(1, loads)

        restored.onComplete()
        playback.assertResult("next stream")
        assertEquals(2, loads)
    }

    @Test
    fun directDnsFailureHasTwoBoundedWaits() {
        val clock = TestScheduler()
        val failure = UnknownHostException("test.invalid")
        var loads = 0
        val source = Single.defer<String> {
            loads++
            Single.error(failure)
        }

        val playback = QueueDnsRetry.load(source) { Completable.timer(it, SECONDS, clock) }.test()
        clock.advanceTimeBy(4, SECONDS)
        assertEquals(1, loads)
        playback.assertEmpty()

        clock.advanceTimeBy(1, SECONDS)
        assertEquals(2, loads)
        clock.advanceTimeBy(14, SECONDS)
        assertEquals(2, loads)

        clock.advanceTimeBy(1, SECONDS)
        playback.assertFailure(UnknownHostException::class.java).assertError { it === failure }
        assertEquals(3, loads)
    }

    @Test
    fun unrelatedExtractionErrorDoesNotWait() {
        val failure = ExtractionException("unavailable")
        val playback = QueueDnsRetry.load(Single.error<String>(failure)) {
            throw AssertionError("Unexpected DNS retry")
        }.test()
        playback.assertFailure(ExtractionException::class.java).assertError { it === failure }
    }

    @Test
    fun disposingTheLoadCancelsTheWait() {
        val restored = CompletableSubject.create()
        var loads = 0
        val source = Single.defer<String> {
            loads++
            Single.error(UnknownHostException("test.invalid"))
        }

        val playback = QueueDnsRetry.load(source) { restored }.test()
        check(restored.hasObservers())
        playback.dispose()
        check(!restored.hasObservers())
        restored.onComplete()

        playback.assertEmpty()
        assertEquals(1, loads)
    }
}
