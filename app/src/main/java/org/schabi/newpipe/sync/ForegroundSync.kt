package org.schabi.newpipe.sync

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.App
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.subscriptions.DiscoveredSubscriptionPeer
import org.schabi.newpipe.sync.subscriptions.SubscriptionLan
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync

/** No worker or background service. Discovery is scoped to a visible app and opted-in peers. */
internal abstract class ForegroundSync : Application.ActivityLifecycleCallbacks {
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    protected val app get() = App.getApp()
    protected var started = 0
    protected var screen: String? = null
    protected var listener: ((String?) -> Unit)? = null
    private var lan: SubscriptionLan? = null
    private var startup: Job? = null
    private var stop: Job? = null
    var requests = emptyList<DiscoveredSubscriptionPeer>()
        private set
    protected var granted = emptySet<String>()
    private var automatic = emptySet<String>()
    private val attempted = mutableMapOf<String, DiscoveredSubscriptionPeer>()
    private val fallback = mutableMapOf<String, Job>()
    protected open val retryDiscovery = false
    /** Granted device IDs mapped to whether automatic exchanges are enabled. */
    protected abstract fun policies(): Map<String, Boolean>
    protected abstract val successMessage: Int
    protected abstract fun open(ids: Set<String>): () -> SubscriptionLan
    protected open fun onAutomatic(id: String) = Unit
    protected open fun onClosed() = Unit
    protected open fun onConnected() = Unit

    protected fun status(message: String) { listener?.invoke(message) }
    protected fun changed() {
        if (started > 0) requests.filter { it.id in automatic }.forEach(::connect)
    }

    companion object { const val ALL = "*" }

    override fun onActivityStarted(activity: Activity) {
        if (++started == 1) {
            stop?.cancel()
            refresh()
        }
    }

    override fun onActivityStopped(activity: Activity) {
        if (--started == 0) stop = scope.launch {
            delay(600)
            if (started == 0) close()
        }
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    fun attach(id: String, callback: (String?) -> Unit) {
        screen = id
        listener = callback
        refresh()
    }

    fun detach(id: String) {
        if (screen == id) {
            screen = null
            listener = null
            refresh()
        }
    }

    fun available(id: String) = requests.any { it.id == id } && id in granted

    fun syncNow(id: String) {
        val target = requests.firstOrNull { it.id == id } ?: return
        if ((id == screen || screen == ALL) && id in granted) connect(target)
    }

    fun refresh() {
        startup?.cancel()
        if (started == 0) return
        startup = scope.launch {
            try {
                val policies = withContext(Dispatchers.IO) { policies() }
                val allowed = policies.filter { (id, auto) -> id == screen || screen == ALL || auto }.keys
                if (allowed.isEmpty()) {
                    close()
                    return@launch
                }
                val auto = allowed.filterTo(mutableSetOf()) { policies.getValue(it) }
                if (allowed == granted && lan != null) {
                    val added = auto - automatic
                    automatic = auto
                    attempted.keys.retainAll(auto)
                    cancelFallbacksExcept(auto)
                    added.forEach(::onAutomatic)
                    if (added.isNotEmpty()) {
                        val ownId = withContext(Dispatchers.IO) { SubscriptionSync.deviceSession(app).deviceId }
                        found(ownId, requests)
                    } else listener?.invoke(null)
                    return@launch
                }
                stopNetwork()
                val create = withContext(Dispatchers.IO) { open(allowed) }
                if (started == 0) return@launch
                val network = create()
                granted = allowed
                automatic = auto
                lan = network
                network.start()
                onConnected()
                automatic.forEach(::onAutomatic)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                stopNetwork()
                listener?.invoke(app.getString(R.string.sync_peer_failed))
            }
        }
    }

    protected fun found(ownId: String, devices: List<DiscoveredSubscriptionPeer>) {
        requests = devices
        val nearby = devices.mapTo(mutableSetOf()) { it.id }
        attempted.keys.retainAll(nearby)
        cancelFallbacksExcept(nearby)
        listener?.invoke(null)
        for (device in devices) {
            val id = device.id
            if (id !in automatic || attempted.put(id, device) == device) continue
            fallback.remove(id)?.cancel()
            // Prefer one initiator. If the other end missed a service-lost event it may
            // still think we are connected. Give it a chance, then initiate from here.
            if (ownId < id) connect(device)
            else if (retryDiscovery) fallback[id] = scope.launch {
                delay(12_000)
                fallback.remove(id)
                if (started > 0 && id in automatic && attempted[id] == device) connect(device)
            }
        }
    }

    private fun cancelFallbacksExcept(ids: Set<String>) {
        (fallback.keys - ids).forEach { fallback.remove(it)?.cancel() }
    }

    private fun connect(device: DiscoveredSubscriptionPeer) {
        runCatching { lan?.connect(device) }.onFailure {
            listener?.invoke(app.getString(R.string.sync_peer_failed))
        }
    }

    protected fun completed(id: String) {
        fallback.remove(id)?.cancel()
        if (id == screen || screen == ALL) listener?.invoke(app.getString(successMessage))
        onAutomatic(id)
    }

    private fun stopNetwork() {
        lan?.close()
        lan = null
        granted = emptySet()
        automatic = emptySet()
        attempted.clear()
        cancelFallbacksExcept(emptySet())
        requests = emptyList()
        onClosed()
    }

    private fun close() {
        startup?.cancel()
        stopNetwork()
    }
}
