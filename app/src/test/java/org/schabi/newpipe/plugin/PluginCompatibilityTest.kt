package org.schabi.newpipe.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.plugin.PluginException
import org.schabi.newpipe.extractor.plugin.PluginManifest
import org.schabi.newpipe.plugin.PluginManager.InstalledPlugin

class PluginCompatibilityTest {
    private fun manifest(api: String) = PluginManifest.parse(
        """{"pluginId":"org.example.replacement","versionCode":1,"name":"Example",
           "apiVersion":"$api","author":"Example","entryClass":"org.example.Service",
           "legacyServiceId":1}"""
    )

    @Test
    fun acceptsPreviousAndCurrentApiWithTheSameServiceId() {
        for (api in listOf("1.0", "1.2", "1.3")) {
            val plugin = manifest(api)
            assertTrue(plugin.isApiCompatible)
            assertEquals(1, PluginManager.serviceIdFor(plugin))
        }
        assertFalse(manifest("1.4").isApiCompatible)
        assertFalse(manifest("2.0").isApiCompatible)
    }

    @Test
    fun rejectsServiceCollisionsAndSilentIdChanges() {
        val installed = InstalledPlugin(
            "org.example.first", "First", 1, "1", "key", "https://example.test", "first", serviceId = 1
        )
        val upgrade = installed.copy(versionCode = 2)
        PluginManager.checkServiceOwnership(upgrade, installed, 1)
        assertThrows(PluginException::class.java) {
            PluginManager.checkServiceOwnership(upgrade.copy(serviceId = 2), installed, 1)
        }
        assertThrows(PluginException::class.java) {
            PluginManager.checkServiceOwnership(upgrade.copy(pluginId = "org.example.second"), installed, 1)
        }
    }
}
