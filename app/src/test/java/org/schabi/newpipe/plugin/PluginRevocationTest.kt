package org.schabi.newpipe.plugin

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.schabi.newpipe.extractor.plugin.PluginRepository.Revocation

class PluginRevocationTest {
    private val sourceRepository = "https://plugins.example/index.json"
    private val pluginId = "org.example.plugin"
    private val withdrawn = Revocation(pluginId, 3, null)

    @Test
    fun aDifferentRepositoryCannotWithdrawTheInstalledPlugin() {
        val revocations = mapOf(PluginManager.BUILTIN_REPOSITORY to listOf(withdrawn))

        assertNull(PluginManager.findCachedRevocation(revocations, sourceRepository, pluginId, 3))
    }

    @Test
    fun aSourceRepositoryCanWithdrawOlderVersionsWhileAllowingAnUpdate() {
        val revocations = mapOf(sourceRepository to listOf(withdrawn))

        assertSame(withdrawn, PluginManager.findCachedRevocation(revocations, sourceRepository, pluginId, 3))
        assertNull(PluginManager.findCachedRevocation(revocations, sourceRepository, pluginId, 4))
    }
}
