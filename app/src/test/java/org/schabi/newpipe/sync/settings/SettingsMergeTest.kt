package org.schabi.newpipe.sync.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsMergeTest {
    private val member = { item: String -> item.substringBefore('\n') }

    @Test
    fun rolesMustAgree() {
        for (a in SettingsMode.entries) for (b in SettingsMode.entries) {
            assertEquals(a.accepts(b), b.accepts(a))
            if (a.accepts(b)) {
                assertEquals(a.sends, b.receives)
                assertEquals(a.receives, b.sends)
            }
        }
        assertFalse(SettingsMode.OFF.accepts(SettingsMode.OFF))
        assertFalse(SettingsMode.SHARE.accepts(SettingsMode.RECEIVE))
        assertTrue(SettingsMode.SHARE.accepts(SettingsMode.SHARE))
        assertTrue(SettingsMode.COPY_FROM.accepts(SettingsMode.COPY_TO))
        assertTrue(SettingsMode.RECEIVE.accepts(SettingsMode.SEND))
    }

    @Test
    fun changesBeatDefaultsAndTiesConvergeWithoutWallClocks() {
        val default = setOf("off")
        val a = SettingsMerge.observe(null, default, default, null)
        val b = SettingsMerge.observe(null, setOf("on"), default, null)
        assertEquals(b, SettingsMerge.combine(b, a, true, null))
        val c = SettingsMerge.observe(a, setOf("other"), default, null)
        assertEquals(c, SettingsMerge.combine(b, c, true, null))
        assertEquals(c, SettingsMerge.combine(c, b, false, null))
        val reset = SettingsMerge.observe(c, default, default, null)
        assertEquals(reset, SettingsMerge.combine(b, reset, false, null))
        assertEquals(reset, SettingsMerge.observe(reset, default, default, null))
    }

    private fun list(previous: SettingValue?, vararg items: String) =
        SettingsMerge.observe(previous, items.toSet(), emptySet(), member)

    @Test
    fun unionRemovalAndExplicitReAddSurviveStaleCopies() {
        val a = list(null, "one", "two")
        val b = list(null, "two", "three")
        val merged = SettingsMerge.combine(a, b, true, member)
        assertEquals(setOf("one", "two", "three"), merged.items)
        val removed = list(merged, "one", "three")
        val added = list(merged, "one", "two", "three", "four")
        val next = SettingsMerge.combine(removed, added, true, member)
        assertEquals(setOf("one", "three", "four"), next.items)
        assertEquals(next, SettingsMerge.combine(added, removed, false, member))
        assertEquals(next, SettingsMerge.combine(next, a, true, member))
        val restored = list(next, "one", "two", "three", "four")
        assertEquals(restored, SettingsMerge.combine(removed, restored, false, member))
    }

    @Test
    fun channelRenamesUseStableIdentity() {
        val a = list(null, "id\nFirst name")
        val b = list(null, "id\nNew name")
        assertEquals(b, SettingsMerge.combine(a, b, true, member))
        assertEquals(emptySet<String>(), SettingsMerge.combine(list(a), b, true, member).items)
    }

    @Test
    fun overrideStaysLocalEvenWhenSourceLaterMatches() {
        val initial = mapOf("key" to SettingValue(setOf("old")))
        val edited = mapOf("key" to SettingValue(setOf("new")))
        assertTrue(SettingsMerge.overrides(emptyMap(), edited, emptySet()).isEmpty())
        val overrides = SettingsMerge.overrides(initial, edited, emptySet())
        assertEquals(setOf("key"), overrides)
        assertEquals(overrides, SettingsMerge.overrides(edited, edited, overrides))
    }
}
