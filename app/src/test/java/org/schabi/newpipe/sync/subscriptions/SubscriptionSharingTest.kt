package org.schabi.newpipe.sync.subscriptions

import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionSharingTest {
    @Test
    fun existingPeerPreferencesRoundTripWithoutChangingIdentityOrPermissions() {
        val modes = mapOf(
            SubscriptionSharing.COMBINE to (true to true),
            SubscriptionSharing.SEND to (true to false),
            SubscriptionSharing.RECEIVE to (false to true),
            SubscriptionSharing.PAUSED to (false to false)
        )
        val original = SubscriptionPeer("local-test", "test", send = false, receive = false)
        for ((mode, flags) in modes) {
            val stored = original.copy(send = flags.first, receive = flags.second)
            assertEquals(mode, stored.sharing)
            assertEquals(stored, original.withSharing(mode))
        }
    }
}
