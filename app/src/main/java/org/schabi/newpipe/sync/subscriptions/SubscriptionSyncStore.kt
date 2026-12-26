package org.schabi.newpipe.sync.subscriptions

import org.schabi.newpipe.database.AppDatabase
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.database.subscription.SubscriptionMembership
import org.schabi.newpipe.database.subscription.SubscriptionSyncRevision
import org.schabi.newpipe.database.subscription.SubscriptionMirror
import org.schabi.newpipe.database.subscription.SubscriptionVersion
import org.schabi.newpipe.extractor.subscription.SubscriptionItem
import java.util.concurrent.Callable
import kotlin.math.absoluteValue

internal data class SubscriptionPreview(
    val revision: Long, val added: Int, val removed: Int, val kept: Int
)

internal class SubscriptionSyncStore(private val db: AppDatabase) {
    fun localSubscriptions() = db.subscriptionDAO().localSubscriptions()

    private val dao get() = db.subscriptionDAO()

    fun prepare(device: String, revision: Long, origin: String?, library: String?): OutgoingSubscriptions =
        db.runInTransaction(Callable {
            val outgoing = snapshot(device, revision)
            if (library == null) return@Callable outgoing
            requireNotNull(origin)
            val versions = observed(origin, library, outgoing.snapshot)
            persist(origin, library, versions)
            outgoing.copy(transfer = SubscriptionTransfer(outgoing.snapshot, library, versions))
        })

    private fun snapshot(device: String, revision: Long): OutgoingSubscriptions {
        val subscriptions = localSubscriptions()
        val supported = subscriptions.mapNotNull {
            val service = SubscriptionSnapshot.serviceKey(it.serviceId) ?: return@mapNotNull null
            // A missing item in a complete snapshot means "unsubscribe" at the receiver.
            // Only skip unsupported services, never silently publish a partial built-in list.
            val url = try {
                SubscriptionSnapshot.canonicalUrl(service, it.url)
            } catch (invalid: Exception) {
                throw IllegalStateException("Cannot sync ${it.name ?: service}. Check its channel URL.", invalid)
            }
            SnapshotChannel(service, url, it.name.orEmpty().ifBlank { url }.take(1024))
        }
        val snapshot = SubscriptionSnapshot(device, revision, supported.distinctBy { it.key })
        check(snapshot.channels.size <= SubscriptionSnapshot.MAX_CHANNELS &&
            snapshot.encode().toByteArray(Charsets.UTF_8).size <= SubscriptionSnapshot.MAX_BYTES) {
            "Subscription snapshot is too large"
        }
        return OutgoingSubscriptions(snapshot, subscriptions.size - supported.size)
    }

    private fun observed(origin: String, library: String, current: SubscriptionSnapshot) =
        SubscriptionLibrary.observe(
            dao.versions(origin).filter { it.library == library }.associate { (it.service to it.url) to it.version },
            current.channels.mapTo(mutableSetOf()) { it.key }
        )

    private fun persist(origin: String, library: String, versions: Map<ChannelKey, Long>) {
        val previous = dao.versions(origin).associateBy { it.service to it.url }
        if (previous.values.any { it.library != library }) dao.forgetVersions(origin)
        dao.saveVersions(versions.mapNotNull { (key, version) ->
            SubscriptionVersion(origin, key.first, key.second, library, version).takeUnless { previous[key] == it }
        })
    }

    fun canReceive(snapshot: SubscriptionSnapshot) =
        canApplySubscriptionRevision(snapshot.revision, dao.acceptedRevision(snapshot.origin))

    fun apply(snapshot: SubscriptionSnapshot): Boolean = receive(SubscriptionTransfer(snapshot))

    // Run exactly the production transaction and roll it back for a first-sync preview.
    // Recheck the counts inside the accepting transaction in case either list changed.
    private class PreviewOnly(val result: SubscriptionPreview) : RuntimeException()

    fun preview(transfer: SubscriptionTransfer, peer: SubscriptionPeer): SubscriptionPreview {
        try {
            receive(transfer, peer, previewOnly = true)
            error("Subscription preview is out of date.")
        } catch (preview: PreviewOnly) {
            return preview.result
        }
    }

    fun receive(
        transfer: SubscriptionTransfer,
        peer: SubscriptionPeer? = null,
        expected: SubscriptionPreview? = null,
        previewOnly: Boolean = false
    ): Boolean = db.runInTransaction(Callable {
        val snapshot = transfer.snapshot
        val origin = snapshot.origin
        if (!canReceive(snapshot)) return@Callable false
        val before = if (previewOnly || expected != null) dao.visibleNow().mapTo(hashSetOf()) { it.uid } else null
        val existing = dao.syncCandidates(SubscriptionSnapshot.serviceIds()).groupBy {
            val service = SubscriptionSnapshot.serviceKey(it.serviceId)!!
            service to runCatching { SubscriptionSnapshot.canonicalUrl(service, it.url) }.getOrDefault(it.url)
        }
        val adopt = transfer.library != null || peer?.sharing == SubscriptionSharing.COPY_IN
        val oldIds = dao.memberIds(origin)
        val retained = mutableSetOf<Long>()
        val versions = transfer.library?.let { library ->
            val local = observed(origin, library, snapshot(origin, snapshot.revision).snapshot)
            SubscriptionLibrary.merge(local, transfer.versions).also { merged ->
                persist(origin, library, merged)
                merged.forEach { (key, version) ->
                    if (version % 2L == 0L && local[key] != version) {
                        existing[key]?.forEach { dao.unsubscribeLocally(it.uid) }
                    }
                }
            }
        }
        for (channel in snapshot.channels) {
            if (versions?.get(channel.key)?.rem(2L) == 0L) continue
            val serviceId = SubscriptionSnapshot.serviceId(channel.service)
            val item = existing[channel.key]?.let { rows -> rows.firstOrNull { it.url == channel.url } ?: rows.first() }
            val id = item?.uid ?: dao.insert(SubscriptionEntity.from(SubscriptionItem(serviceId, channel.url, channel.name)))
            if (adopt) {
                dao.addMembership(SubscriptionMembership(id, SubscriptionMembership.LOCAL))
                dao.show(serviceId, item?.url ?: channel.url)
            } else {
                dao.addMembership(SubscriptionMembership(id, origin))
                retained.add(id)
            }
        }
        for (id in oldIds) {
            if (id in retained || peer?.sharing == SubscriptionSharing.COPY_IN) continue
            dao.removeMembership(id, origin)
            dao.deleteIfUnowned(id)
        }
        if (peer?.strict == true) {
            val current = dao.mirror()
            check(current == null || current == origin) { "Another device is already mirrored." }
            if (current == null) dao.followStrictly(SubscriptionMirror(origin))
        }
        dao.setAcceptedRevision(SubscriptionSyncRevision(origin, snapshot.revision))
        if (before != null) {
            val after = dao.visibleNow().mapTo(hashSetOf()) { it.uid }
            val result = SubscriptionPreview(snapshot.revision, (after - before).size,
                (before - after).size, before.intersect(after).size)
            if (previewOnly) throw PreviewOnly(result)
            check(result == expected) { "Subscriptions changed. Review the new preview." }
        }
        true
    })

    fun purge(confirmedCount: Int? = null): Int {
        return db.runInTransaction(Callable {
            val dao = db.subscriptionDAO()
            check(confirmedCount == null || confirmedCount == dao.peerOnlyCount()) {
                "The subscription list changed. Review the count and try again."
            }
            dao.clearSyncRules()
            val count = dao.deletePeerOnly()
            dao.deletePeerMemberships()
            dao.allowAcceptedRevisionReplay()
            count
        })
    }
}

// Purge negates the watermark to allow that same snapshot to materialize once again.
internal fun canApplySubscriptionRevision(incoming: Long, stored: Long?): Boolean {
    val revision = stored ?: 0
    return incoming > revision.absoluteValue || (revision < 0 && incoming == -revision)
}
