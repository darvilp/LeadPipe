package org.schabi.newpipe.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.plugin.PluginException
import org.schabi.newpipe.extractor.plugin.PluginLogin
import org.schabi.newpipe.extractor.plugin.PluginManifest
import org.schabi.newpipe.plugin.PluginManager.InstalledPlugin

class PluginCompatibilityTest {
    private fun manifest(api: String, id: String = "org.example.replacement") = PluginManifest.parse(
        """{"pluginId":"$id","versionCode":1,"name":"Example",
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
    fun existingThirdPartyPluginsKeepTheirPre57NamespaceAcrossUpdates() {
        val plugin = manifest("1.0")
        val old = InstalledPlugin(
            plugin.pluginId, "Example", 1, "1", "key", "https://example.test", "old"
        )
        val soundcloud = manifest("1.0", "org.pipepipe.plugin.soundcloud")
        assertEquals(1, PluginManager.installedServiceId(old.copy(pluginId = soundcloud.pluginId), soundcloud))

        // The ID assigned by .72 even when this third-party plugin declared legacy ID 1.
        val oldId = 1261393541
        assertEquals(oldId, PluginManager.installedServiceId(old, plugin))
        assertEquals(oldId, PluginManager.installedServiceId(old.copy(serviceId = oldId), manifest("1.3")))
        assertEquals(1, PluginManager.installedServiceId(old.copy(serviceId = 1), plugin))
        assertThrows(PluginException::class.java) {
            PluginManager.installedServiceId(old.copy(serviceId = 3), plugin)
        }
    }

    @Test
    fun invalidOldPluginSettingsCannotDisruptAccountInitialization() {
        val login = PluginManifest.parse(
            """{"pluginId":"org.example.account","versionCode":1,"name":"Example",
               "apiVersion":"1.3","author":"Example","entryClass":"org.example.Service",
               "login":{"type":"token","key":"access"}}"""
        ).login!!
        val values = mapOf("access" to false, PluginLogin.FUNCTIONS_KEY to "old",
            PluginLogin.OVERRIDE_ENABLED_KEY to true, "unrelated" to 3)
        assertEquals(listOf("access", PluginLogin.FUNCTIONS_KEY), PluginManager.invalidLoginKeys(login, values))
        assertTrue(PluginManager.invalidLoginKeys(login,
            mapOf("access" to "saved", PluginLogin.FUNCTIONS_KEY to setOf("video"))).isEmpty())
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
