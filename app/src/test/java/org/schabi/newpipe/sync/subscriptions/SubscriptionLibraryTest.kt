package org.schabi.newpipe.sync.subscriptions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionLibraryTest {
    private val shared = "youtube" to "common"
    private val tv = "youtube" to "tv"
    private val phone = "youtube" to "phone"

    @Test
    fun firstExchangeIsAUnionAndStaleDevicesCannotResurrectRemovals() {
        val a = SubscriptionLibrary.observe(emptyMap(), setOf(shared, phone))
        val b = SubscriptionLibrary.observe(emptyMap(), setOf(shared, tv))
        val union = SubscriptionLibrary.merge(a, b)
        assertEquals(setOf(shared, phone, tv), union.keys)
        val removed = SubscriptionLibrary.observe(union, setOf(phone, tv))
        assertEquals(2L, removed[shared])
        assertEquals(removed, SubscriptionLibrary.merge(removed, b))
        assertEquals(removed, SubscriptionLibrary.merge(union, removed))
        val followed = SubscriptionLibrary.observe(removed, union.keys)
        assertEquals(3L, followed[shared])
        assertEquals(followed, SubscriptionLibrary.merge(followed, removed))
    }

    @Test
    fun concurrentChangesCommuteAndRepeatedExchangeIsStable() {
        val initial = SubscriptionLibrary.observe(emptyMap(), setOf(shared))
        val a = SubscriptionLibrary.observe(initial, setOf(phone))
        val b = SubscriptionLibrary.observe(initial, setOf(tv))
        val merged = SubscriptionLibrary.merge(a, b)
        assertEquals(mapOf(phone to 1L, tv to 1L, shared to 2L), merged)
        assertEquals(merged, SubscriptionLibrary.merge(b, a))
        assertEquals(merged, SubscriptionLibrary.observe(merged, setOf(phone, tv)))
    }

    @Test
    fun reviewIsRequiredForNewIncomingRelationshipsAndDoesNotGrantRemoteControl() {
        val pair = SubscriptionPeer("device", "pin", send = false, receive = false)
        for (mode in SubscriptionSharing.entries) {
            val configured = pair.configure(mode)
            assertEquals(mode.receive, configured.review)
            assertFalse(configured.allowRemote)
            assertFalse(configured.automatic)
            assertEquals(mode == SubscriptionSharing.SHARED, configured.library != null)
            assertEquals(pair, configured.configure(SubscriptionSharing.PAUSED))
        }
        val strict = pair.configure(SubscriptionSharing.RECEIVE, true)
        assertTrue(strict.strict)
        assertFalse(strict.configure(SubscriptionSharing.COMBINE).strict)
        assertTrue(runCatching { pair.configure(SubscriptionSharing.SHARED, true) }.isFailure)
    }
}
