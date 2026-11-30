package org.polyfrost.gradle

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ModLoaderTest {
    @Test
    fun `the loader comes from the node suffix, not the minecraft version`() {
        assertEquals(ModLoader.FABRIC, ModLoader.ofNode("1.21.11-fabric"))
        assertEquals(ModLoader.ORNITHE, ModLoader.ofNode("1.8.9-ornithe"))
        assertEquals(ModLoader.FABRIC, ModLoader.ofNode("1.8.9-fabric"))
        assertEquals(ModLoader.NEOFORGE, ModLoader.ofNode("26.3-neoforge"))
        assertEquals(ModLoader.FORGE, ModLoader.ofNode("1.20.1-forge"))
    }

    @Test
    fun `a node without a loader suffix has no loader`() {
        assertNull(ModLoader.ofNode("1.21.11"))
        assertNull(ModLoader.ofNode("1.21.11-quilt"))
    }

    @Test
    fun `the minecraft version is the node without its loader suffix`() {
        assertEquals("1.21.11", ModLoader.minecraftOf("1.21.11-fabric"))
        assertEquals("26.1-snapshot-1", ModLoader.minecraftOf("26.1-snapshot-1-fabric"))
        assertEquals("1.21.11", ModLoader.minecraftOf("1.21.11"))
    }

    @Test
    fun `a node without a loader fails with the naming rule`() {
        val error = assertThrows<GradleException> { ModLoader.requireNode("1.21.11") }
        assertTrue(error.message.orEmpty().contains("1.21.11-fabric"), error.message)
    }

    @Test
    fun `the loader prints as its id`() {
        assertEquals("ornithe", "${ModLoader.ORNITHE}")
        assertEquals(listOf("fabric", "ornithe", "neoforge", "forge"), ModLoader.ids)
    }

    @Test
    fun `vcs version defaults to the newest fabric node`() {
        assertEquals("26.3-fabric", PolyfrostSettingsExtension.newestFabricNode(PolyfrostSettingsExtension.DEFAULT_VERSIONS))
        val nodes = linkedMapOf("1.21.11-fabric" to "1.21.11", "26.3-neoforge" to "26.3", "1.8.9-ornithe" to "1.8.9")
        assertEquals("1.21.11-fabric", PolyfrostSettingsExtension.newestFabricNode(nodes))
        assertEquals("1.8.9-ornithe", PolyfrostSettingsExtension.newestFabricNode(mapOf("1.8.9-ornithe" to "1.8.9")))
    }
}
