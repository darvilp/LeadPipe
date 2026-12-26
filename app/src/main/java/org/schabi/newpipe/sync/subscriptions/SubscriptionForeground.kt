package org.schabi.newpipe.sync.subscriptions

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.disposables.Disposable
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.ForegroundSync
import java.util.concurrent.TimeUnit

internal object SubscriptionForeground : ForegroundSync() {
    override val retryDiscovery = true
    override val successMessage = R.string.subscriptions_transferred
    private var edits: Disposable? = null

    override fun policies(): Map<String, Boolean> {
        if (!SubscriptionSync.isEnabled(app)) return emptyMap()
        return SubscriptionSync.pairedDevices(app).filter { it.send || it.receive }
            .associate { it.id to it.automatic }
    }

    override fun open(ids: Set<String>): () -> SubscriptionLan {
        val session = SubscriptionSync.session(app)
        val tls = SubscriptionTls.load()
        return {
            SubscriptionLan(app, session, tls, { found(session.deviceId, it) }, ::status,
                { _, _, decide -> decide(false, false) }, subscriptionAccess = ids::contains,
                onSubscriptions = { completed(it); refresh() })
        }
    }

    override fun onConnected() {
        // Only changes to local ownership matter. Metadata updates and repeated imports
        // must not bounce the same snapshot back and forth.
        edits = NewPipeDatabase.getInstance(app).subscriptionDAO().observeLocalIds()
            .distinctUntilChanged().skip(1).debounce(1200, TimeUnit.MILLISECONDS)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe({ changed() }, { status(app.getString(R.string.sync_peer_failed)) })
    }

    override fun onClosed() {
        edits?.dispose()
        edits = null
    }
}
