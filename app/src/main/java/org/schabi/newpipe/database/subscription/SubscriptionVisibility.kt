package org.schabi.newpipe.database.subscription

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** One source can control visibility. Never remove local ownership when following strictly. */
@Entity(tableName = "subscription_mirror")
data class SubscriptionMirror(@PrimaryKey val origin: String)

/** Survives a channel being dropped by its source and subsequently reappearing. */
@Entity(tableName = "subscription_hidden", primaryKeys = ["service_id", "url"])
data class HiddenSubscription(
    @ColumnInfo(name = "service_id") val serviceId: Int,
    val url: String,
    val name: String
)

@Entity(tableName = "subscription_versions", primaryKeys = ["origin", "service", "url"])
data class SubscriptionVersion(
    val origin: String,
    val service: String,
    val url: String,
    val library: String,
    val version: Long
)

// These are the built-in IDs supported by SubscriptionSnapshot. Plugins stay device-local.
// Apply the same predicate to lists, feed rows and refresh work. Sync itself reads raw ownership.
internal const val VISIBLE_SUBSCRIPTIONS = """(SELECT ch.* FROM subscriptions ch
    WHERE ch.service_id NOT IN (0, 5, 6) OR
    CASE WHEN EXISTS (SELECT 1 FROM subscription_mirror) THEN EXISTS (
        SELECT 1 FROM subscription_memberships m JOIN subscription_mirror p ON m.origin = p.origin
        WHERE m.subscription_id = ch.uid
    ) ELSE NOT EXISTS (
        SELECT 1 FROM subscription_hidden h WHERE h.service_id = ch.service_id AND h.url = ch.url
    ) END)"""
