package org.schabi.newpipe.sync.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.ForegroundSync
import org.schabi.newpipe.sync.subscriptions.SubscriptionLan
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync
import org.schabi.newpipe.sync.subscriptions.SubscriptionTls

internal object SettingsSync : ForegroundSync() {
    override val successMessage = R.string.sync_transfer_done
    private val deferred = mutableMapOf<String, Job>()

    override fun policies() = SubscriptionSync.pairedDevices(app).mapNotNull { peer ->
        val policy = SettingsStore(app, peer).state().policy
        if (policy.mode == SettingsMode.OFF) null else peer.id to policy.automatic
    }.toMap()

    override fun open(ids: Set<String>): () -> SubscriptionLan {
        val session = SubscriptionSync.deviceSession(app)
        val tls = SubscriptionTls.load()
        return {
            SubscriptionLan(app, session, tls, { found(session.deviceId, it) }, ::status,
                { _, _, decide -> decide(false, false) }, settingsAccess = ids::contains, onSettings = ::completed)
        }
    }

    override fun onClosed() {
        deferred.values.forEach { it.cancel() }
        deferred.clear()
    }

    fun busyPlaying(): Boolean = app.carConnectionState.activePlayer?.playWhenReady == true

    override fun onAutomatic(id: String) {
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

}
