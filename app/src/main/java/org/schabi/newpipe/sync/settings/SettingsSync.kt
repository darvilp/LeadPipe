package org.schabi.newpipe.sync.settings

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
import org.schabi.newpipe.sync.subscriptions.SubscriptionTls

/** No worker or background service. Discovery is scoped to a visible app and opted-in peers. */
internal object SettingsSync : Application.ActivityLifecycleCallbacks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = App.getApp()
    private var started = 0
    private var screen: String? = null
    private var listener: ((String?) -> Unit)? = null
    private var lan: SubscriptionLan? = null
    private var startup: Job? = null
    private var stop: Job? = null
    private var requests = emptyList<DiscoveredSubscriptionPeer>()
    private var granted = emptySet<String>()
    private var automatic = emptySet<String>()
    private val attempted = mutableSetOf<String>()
    private val deferred = mutableMapOf<String, Job>()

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
        if (id == screen && id in granted) connect(target)
    }

    fun refresh() {
        startup?.cancel()
        if (started == 0) return
        startup = scope.launch {
            try {
                val policies = withContext(Dispatchers.IO) {
                    SubscriptionSync.pairedDevices(app).associate { peer ->
                        peer.id to SettingsStore(app, peer).state().policy
                    }
                }
                val allowed = policies.filter { (id, policy) ->
                    policy.mode != SettingsMode.OFF && (id == screen || policy.automatic)
                }.keys
                if (allowed.isEmpty()) {
                    close()
                    return@launch
                }
                val auto = allowed.filterTo(mutableSetOf()) { policies.getValue(it).automatic }
                if (allowed == granted && lan != null) {
                    val added = auto - automatic
                    automatic = auto
                    attempted.retainAll(auto)
                    added.forEach(::applyWhenIdle)
                    if (added.isNotEmpty()) {
                        val ownId = withContext(Dispatchers.IO) { SubscriptionSync.deviceSession(app).deviceId }
                        found(ownId, requests)
                    } else listener?.invoke(null)
                    return@launch
                }
                stopNetwork()
                val (session, tls) = withContext(Dispatchers.IO) {
                    SubscriptionSync.deviceSession(app) to SubscriptionTls.load()
                }
                if (started == 0) return@launch
                granted = allowed
                automatic = auto
                lan = SubscriptionLan(app, session, tls, { found(session.deviceId, it) },
                    { message -> listener?.invoke(message) }, { _, _, decide -> decide(false, false) },
                    settingsAccess = allowed::contains, onSettings = ::completed)
                lan?.start()
                automatic.forEach(::applyWhenIdle)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                stopNetwork()
                listener?.invoke(app.getString(R.string.sync_peer_failed))
            }
        }
    }

    private fun found(ownId: String, devices: List<DiscoveredSubscriptionPeer>) {
        requests = devices
        attempted.retainAll(devices.map { it.id }.toSet())
        listener?.invoke(null)
        for (device in devices) {
            // A deterministic initiator prevents simultaneous exchanges.
            if (device.id in automatic && ownId < device.id && attempted.add(device.id)) connect(device)
        }
    }

    private fun connect(device: DiscoveredSubscriptionPeer) {
        runCatching { lan?.connect(device) }.onFailure {
            listener?.invoke(app.getString(R.string.sync_peer_failed))
        }
    }

    private fun completed(id: String) {
        if (id == screen) listener?.invoke(app.getString(R.string.sync_transfer_done))
        applyWhenIdle(id)
    }

    fun busyPlaying(): Boolean = app.carConnectionState.activePlayer?.playWhenReady == true

    private fun applyWhenIdle(id: String) {
        deferred.remove(id)?.cancel()
        deferred[id] = scope.launch {
            try {
                val store = withContext(Dispatchers.IO) {
                    SubscriptionSync.peer(app, id)?.let { SettingsStore(app, it) }
                } ?: return@launch
                val review = withContext(Dispatchers.IO) { store.review() }
                if (review.state.policy.mode == SettingsMode.OFF) {
                    refresh()
                    return@launch
                }
                if (!review.canAutoApply) return@launch
                if (busyPlaying() && id == screen) listener?.invoke(app.getString(R.string.sync_wait_idle))
                while (started > 0 && busyPlaying()) {
                    delay(5000)
                }
                if (started == 0 || id !in granted) return@launch
                withContext(Dispatchers.IO) { store.apply(review) }
                if (id == screen) listener?.invoke(app.getString(R.string.sync_applied))
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (id == screen) listener?.invoke(app.getString(R.string.sync_preview_stale))
            }
        }
    }

    private fun stopNetwork() {
        lan?.close()
        lan = null
        granted = emptySet()
        automatic = emptySet()
        attempted.clear()
        requests = emptyList()
        deferred.values.forEach { it.cancel() }
        deferred.clear()
    }

    private fun close() {
        startup?.cancel()
        stopNetwork()
    }
}
