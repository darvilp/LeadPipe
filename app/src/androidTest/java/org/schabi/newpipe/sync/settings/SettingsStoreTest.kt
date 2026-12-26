package org.schabi.newpipe.sync.settings

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.subscriptions.SubscriptionPeer
import org.schabi.newpipe.sync.subscriptions.SubscriptionSync
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SettingsStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val key = "settings-test-" + UUID.randomUUID()
    private val directory = File(app.cacheDir, key).apply { mkdirs() }
    private val context = object : ContextWrapper(app) {
        override fun getNoBackupFilesDir(): File = directory
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
            app.getSharedPreferences(key, mode)
    }
    private val peer = SubscriptionPeer(UUID.randomUUID().toString(), "test", false, false)
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    private val store = SettingsStore(context, peer)
    private val shorts = app.getString(R.string.filter_shorts_key)
    private val ai = app.getString(R.string.exclude_ai_auto_queue_key)
    private val focus = app.getString(R.string.require_audio_focus_key)
    private val policy = SettingsPolicy(SettingsMode.RECEIVE, setOf(shorts, ai), automatic = true)

    init {
        SubscriptionSync.addPair(context, SubscriptionSync.deviceSession(context), peer)
    }

    @After
    fun cleanup() {
        app.deleteSharedPreferences(key)
        directory.deleteRecursively()
    }

    private fun receive(vararg values: Pair<String, Boolean>) {
        val data = values.associate { (id, value) -> id to SettingValue(setOf(value.toString())) }
        store.receive(store.state().generation, data.keys, data.encode())
    }

    @Test
    fun onlyExplicitlyAllowedSettingsAreShared() {
        assertEquals(SettingsMode.OFF, store.state().policy.mode)
        val defaults = store.registry.defaults
        assertTrue(shorts in defaults && ai in defaults)
        assertFalse(app.getString(R.string.autoplay_key) in defaults)
        for (id in listOf(focus, app.getString(R.string.cast_receiver_enabled_key),
            app.getString(R.string.android_auto_audio_focus_key), app.getString(R.string.youtube_cookies_key),
            app.getString(R.string.proxy_token_key), app.getString(R.string.sponsor_block_youtube_api_url_key),
            app.getString(R.string.download_path_video_key), "cast_controller_tokens")) {
            assertFalse(id in store.registry.all)
        }
        prefs.edit().putString("cast_controller_tokens", "private").commit()
        store.configure(SettingsPolicy(SettingsMode.SEND, defaults))
        val payload = store.outgoing(store.state().generation, defaults)
        assertFalse(payload.toString().contains("private"))
        assertEquals(defaults, payload.keys().asSequence().toSet())
        assertFalse(SubscriptionSync.isEnabled(context))
    }

    @Test
    fun reviewOverridesStrictMirrorAndReset() {
        store.configure(policy)
        receive(shorts to true, ai to true)
        assertFalse(store.review().canAutoApply)
        assertFalse(prefs.contains(shorts))
        store.apply(store.review())
        prefs.edit().putBoolean(shorts, false).commit()
        receive(shorts to false, ai to false)
        assertTrue(store.review().canAutoApply)
        store.apply(store.review())
        receive(shorts to true, ai to true)
        val preview = SettingsStore(context, peer).review()
        assertEquals(setOf(shorts), preview.overrides)
        assertEquals(setOf(ai), preview.changes.keys)
        store.apply(preview)
        assertFalse(prefs.getBoolean(shorts, true))
        assertTrue(prefs.getBoolean(ai, false))
        store.apply(store.review(), shorts)
        assertTrue(prefs.getBoolean(shorts, false))
        assertTrue(store.review().overrides.isEmpty())
        store.configure(policy.copy(allowOverrides = false))
        prefs.edit().putBoolean(shorts, false).commit()
        receive(shorts to true)
        store.apply(store.review())
        assertTrue(prefs.getBoolean(shorts, false))
    }

    @Test
    fun newSettingsRequireFreshConsentAndCannotFollowTwoSources() {
        val initial = policy.copy(keys = setOf(shorts))
        store.configure(initial)
        receive(shorts to true)
        store.apply(store.review())

        val other = SubscriptionPeer(UUID.randomUUID().toString(), "other", false, false)
        SubscriptionSync.addPair(context, SubscriptionSync.deviceSession(context), other)
        val second = SettingsStore(context, other)
        assertTrue(runCatching { second.configure(initial) }.isFailure)
        second.configure(policy.copy(keys = setOf(ai)))
        assertTrue(runCatching { store.configure(policy) }.isFailure)
        second.configure(SettingsPolicy(SettingsMode.OFF, emptySet()))

        store.configure(policy)
        receive(shorts to false, ai to true)
        val review = store.review()
        assertFalse(review.canAutoApply)
        assertTrue(prefs.getBoolean(shorts, false))
        assertFalse(prefs.contains(ai))
        store.apply(review)
        receive(ai to false)
        assertTrue(store.review().canAutoApply)
    }

    @Test
    fun oneTimeCopyCannotBecomeAnOngoingGrant() {
        store.configure(policy.copy(mode = SettingsMode.COPY_FROM, automatic = false))
        receive(shorts to true)
        assertTrue(runCatching { receive(shorts to false) }.isFailure)
        store.apply(store.review())
        assertEquals(SettingsMode.OFF, store.state().policy.mode)
        assertTrue(runCatching { receive(shorts to false) }.isFailure)
        assertTrue(prefs.getBoolean(shorts, false))
    }

    @Test
    fun stalePreviewRevokedScopesAndMalformedValuesNeverOverwriteLocalChanges() {
        store.configure(policy)
        receive(shorts to true, ai to true)
        val preview = store.review()
        prefs.edit().putBoolean(shorts, true).commit()
        assertTrue(runCatching { store.apply(preview) }.isFailure)
        val previous = store.state().generation
        store.configure(policy.copy(keys = setOf(ai)))
        assertTrue(runCatching { store.receive(previous, setOf(ai), JSONObject()) }.isFailure)
        assertTrue(runCatching { receive(shorts to false) }.isFailure)
        val invalid = mapOf(ai to SettingValue(setOf("yes"))).encode()
        assertTrue(runCatching { store.receive(store.state().generation, setOf(ai), invalid) }.isFailure)
        assertFalse(prefs.contains(ai))
        // The valid, still-selected part of the original preview survives a rejected frame.
        val remaining = store.review()
        assertEquals(mapOf(ai to SettingValue(setOf("true"))), remaining.proposed)
        assertFalse(remaining.canAutoApply)
        prefs.edit().putBoolean(shorts, false).commit()
        store.apply(store.review())
        assertTrue(prefs.getBoolean(ai, false))
        assertFalse(prefs.getBoolean(shorts, true))
    }

    @Test
    fun unselectedFieldsStayLocalAndForgettingDropsPendingAccess() {
        store.configure(policy)
        val values = mapOf(shorts to SettingValue(setOf("true")), focus to SettingValue(setOf("true"))).encode()
        store.receive(store.state().generation, setOf(shorts), values)
        assertEquals(setOf(shorts), store.review().changes.keys)
        val review = store.review()
        SubscriptionSync.changePeer(context, peer, null)
        assertTrue(runCatching { store.apply(review) }.isFailure)
        SubscriptionSync.addPair(context, SubscriptionSync.deviceSession(context), peer)
        assertEquals(SettingsMode.OFF, store.state().policy.mode)
        assertFalse(prefs.contains(focus))
        assertFalse(prefs.contains(shorts))
    }
}
