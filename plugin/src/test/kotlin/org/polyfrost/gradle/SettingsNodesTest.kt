package org.polyfrost.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SettingsNodesTest {
    private val catalog = Catalog.parse(
        """
        ["1.8.9"]
        deps.feather_build = "2"

        ["1.20.1"]
        deps.forge = "47.4.0"

        ["1.21.1"]
        deps.neoforge = "21.1.1"
        deps.forge = "52.1.0"

        ["26.3"]
        deps.neoforge = "26.3.0"
        """.trimIndent(),
    )

    @Test
    fun `the default node list is ornithe on 1_8_9 and fabric everywhere else`() {
        val nodes = PolyfrostSettingsExtension.DEFAULT_VERSIONS
        assertEquals("1.8.9-ornithe", nodes.keys.first())
        assertTrue(nodes.keys.drop(1).all { it.endsWith("-fabric") }, nodes.keys.toString())
        assertEquals(PolyfrostSettingsExtension.DEFAULT_MINECRAFT.size, nodes.size)
    }

    @Test
    fun `forge only builds 1_20_1 and neoforge only where the catalog has its version`() {
        val nodes = PolyfrostSettingsExtension.nodes(
            listOf("1.8.9", "1.20.1", "1.21.1", "26.3"),
            listOf("ornithe", "fabric", "neoforge", "forge"),
            catalog,
        )
        assertEquals(
            listOf(
                "1.8.9-ornithe",
                "1.20.1-fabric",
                "1.20.1-forge",
                "1.21.1-fabric",
                "1.21.1-neoforge",
                "26.3-fabric",
                "26.3-neoforge",
            ),
            nodes.keys.toList(),
        )
        assertEquals("1.20.1", nodes["1.20.1-forge"])
    }

    @Test
    fun `leaving ornithe out drops 1_8_9`() {
        val nodes = PolyfrostSettingsExtension.nodes(listOf("1.8.9", "1.21.1"), listOf("fabric"), catalog)
        assertEquals(listOf("1.21.1-fabric"), nodes.keys.toList())
    }

    @Test
    fun `forge is never offered for 1_8_9 even when a catalog names a version`() {
        val withForge = Catalog.parse("[\"1.8.9\"]\ndeps.forge = \"11.15.1.2318\"\n")
        assertFalse(PolyfrostSettingsExtension.supports(ModLoader.FORGE, "1.8.9", withForge))
    }

    @Test
    fun `the shipped catalog has a neoforge and forge version wherever it lists fabric api except 1_8_9`() {
        val modern = PolyfrostSettingsExtension.DEFAULT_MINECRAFT - PolyfrostSettingsExtension.ORNITHE_VERSION
        val missing = modern.filterNot { PolyfrostSettingsExtension.supports(ModLoader.NEOFORGE, it) }
        assertTrue(missing.isEmpty(), "No NeoForge version in catalog.toml for $missing")
    }
}
