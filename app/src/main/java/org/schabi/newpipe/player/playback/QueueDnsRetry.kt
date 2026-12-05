package org.schabi.newpipe.player.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED
import android.util.Log
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Single
import org.schabi.newpipe.ktx.hasAssignableCause
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit.SECONDS

/** Keeps a queue source pending a little longer when the stream loader exhausts its DNS retries. */
internal object QueueDnsRetry {
    private val delaysSeconds = longArrayOf(5, 15)

    @JvmStatic
    fun <T : Any> load(context: Context, source: Single<T>): Single<T> = load(source) { delay ->
        Completable.timer(delay, SECONDS).ambWith(
            Completable.defer {
                val connectivity = context.getSystemService(ConnectivityManager::class.java)
                if (connectivity == null) Completable.never() else awaitNetworkRecovery(connectivity)
            }.onErrorResumeNext { error ->
                // Android can decline callback registration. The timed retry still applies.
                Log.w("QueueDnsRetry", "Could not watch the default network", error)
                Completable.never()
            },
        )
    }

    fun <T : Any> load(source: Single<T>, waitBeforeRetry: (Long) -> Completable): Single<T> =
        retry(source, waitBeforeRetry, 0)

    private fun <T : Any> retry(
        source: Single<T>,
        waitBeforeRetry: (Long) -> Completable,
        attempt: Int,
    ): Single<T> = source.onErrorResumeNext { error ->
        if (attempt >= delaysSeconds.size || !error.hasAssignableCause<UnknownHostException>()) {
            Single.error(error)
        } else {
            waitBeforeRetry(delaysSeconds[attempt]).andThen(retry(source, waitBeforeRetry, attempt + 1))
        }
    }

    private fun awaitNetworkRecovery(connectivity: ConnectivityManager): Completable =
        Completable.create { emitter ->
            val initialNetwork = connectivity.activeNetwork
            val initiallyValidated = initialNetwork != null &&
                connectivity.getNetworkCapabilities(initialNetwork)?.hasCapability(NET_CAPABILITY_VALIDATED) == true
            val callback = object : ConnectivityManager.NetworkCallback() {
                private var lostValidation = !initiallyValidated

                override fun onLost(network: Network) {
                    lostValidation = true
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    if (!capabilities.hasCapability(NET_CAPABILITY_VALIDATED)) {
                        lostValidation = true
                    } else if (lostValidation || network != initialNetwork) {
                        emitter.onComplete()
                    }
                }
            }
            connectivity.registerDefaultNetworkCallback(callback)
            emitter.setCancellable { connectivity.unregisterNetworkCallback(callback) }
        }
}
