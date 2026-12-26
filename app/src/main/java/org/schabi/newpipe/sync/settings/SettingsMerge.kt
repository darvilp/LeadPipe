package org.schabi.newpipe.sync.settings

/** All roles are relative to this device. A one-time grant never authorizes ongoing changes. */
internal enum class SettingsMode {
    OFF, SEND, RECEIVE, SHARE, COPY_TO, COPY_FROM;

    val sends get() = this == SEND || this == SHARE || this == COPY_TO
    val receives get() = this == RECEIVE || this == SHARE || this == COPY_FROM
    val once get() = this == COPY_FROM || this == COPY_TO

    fun accepts(other: SettingsMode) = when (this) {
        OFF -> false
        SHARE -> other == SHARE
        SEND -> other == RECEIVE || other == COPY_FROM
        RECEIVE -> other == SEND || other == COPY_TO
        COPY_TO -> other == COPY_FROM || other == RECEIVE
        COPY_FROM -> other == COPY_TO || other == SEND
    }
}

// A switch or choice is a singleton. A selection (e.g. filter pages) is a single preference.
// Only actual lists, e.g. blocked channels, have independent member revisions.
internal data class SettingValue(
    val items: Set<String>,
    val revision: Long = 0,
    val members: Map<String, Long> = emptyMap()
)

internal typealias Snapshot = Map<String, SettingValue>

/**
 * Pair-local logical clocks avoid relying on either device's wall clock. A removed entry keeps
 * an even revision, so a stale copy cannot reintroduce it. Only previously shared keys need clocks.
 */
internal object SettingsMerge {
    fun observe(
        previous: SettingValue?,
        current: Set<String>,
        default: Set<String>,
        member: ((String) -> String)?
    ): SettingValue {
        if (previous?.items == current) return previous
        if (member == null) {
            val revision = when {
                previous != null -> previous.revision + 1
                current == default -> 0L
                else -> 1L
            }
            return SettingValue(current, revision)
        }
        val versions = previous?.members.orEmpty().toMutableMap()
        val present = current.mapTo(hashSetOf(), member)
        for (id in versions.keys + present) {
            val version = versions[id] ?: 0
            if ((version % 2L != 0L) != (id in present)) versions[id] = version + 1
        }
        return SettingValue(current, members = versions)
    }

    fun combine(
        local: SettingValue,
        remote: SettingValue,
        remoteWinsTie: Boolean,
        member: ((String) -> String)?
    ): SettingValue {
        if (member == null) {
            return if (remote.revision > local.revision ||
                remote.revision == local.revision && remoteWinsTie) remote else local
        }
        val versions = local.members.toMutableMap()
        remote.members.forEach { (id, n) -> versions[id] = maxOf(versions[id] ?: 0, n) }
        val localItems = local.items.associateBy(member)
        val remoteItems = remote.items.associateBy(member)
        val items = linkedSetOf<String>()
        for ((id, n) in versions) {
            if (n % 2L == 0L) continue
            // Channel exceptions can have two display names for the same channel ID.
            val takeRemote = (remote.members[id] ?: 0) > (local.members[id] ?: 0) ||
                remote.members[id] == local.members[id] && remoteWinsTie
            items.add(if (takeRemote) remoteItems.getValue(id) else localItems.getValue(id))
        }
        return SettingValue(items, members = versions)
    }

    fun overrides(applied: Snapshot, current: Snapshot, sticky: Set<String>): Set<String> =
        sticky + applied.keys.filter { it in current && applied[it]?.items != current[it]?.items }
}
