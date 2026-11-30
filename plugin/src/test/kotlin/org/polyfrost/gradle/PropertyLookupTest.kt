package org.polyfrost.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PropertyLookupTest {
    private val catalog = Catalog.parse(
        """
        deps.oneconfig = "1.0.0"
        deps.fabric_api = "global"

        [fabric]
        deps.fabric_loader = "0.19.3"

        ["1.21.11"]
        deps.fabric_api = "0.141.6+1.21.11"
        deps.feather_build = "2"
        mod.mc_releases = ["1.21.11"]
        """.trimIndent(),
    )

    private val scopes = PropertyLookup.scopesFor("1.21.11-fabric", "1.21.11", ModLoader.FABRIC)

    private fun lookup(
        local: Map<String, String>,
        lists: Map<String, List<String>> = emptyMap(),
        modToml: Catalog? = null,
    ) = PropertyLookup(scopes, catalog, modToml, local::get) { key -> lists[key] ?: local[key]?.let { listOf(it) } }

    @Test
    fun `mod toml value wins over the catalog`() {
        assertEquals("1.9.3", lookup(mapOf("deps.oneconfig" to "1.9.3")).find("deps.oneconfig"))
    }

    @Test
    fun `catalog fills in what the mod toml leaves out`() {
        assertEquals("1.0.0", lookup(emptyMap()).find("deps.oneconfig"))
    }

    @Test
    fun `per-version catalog entry wins over the global catalog entry`() {
        assertEquals("0.141.6+1.21.11", lookup(emptyMap()).find("deps.fabric_api"))
    }

    @Test
    fun `loader catalog entry applies to every node of that loader`() {
        assertEquals("0.19.3", lookup(emptyMap()).find("deps.fabric_loader"))
    }

    @Test
    fun `every alias is checked in the mod toml before any catalog entry`() {
        val result = lookup(mapOf("feather_build" to "1")).find("deps.feather_build", "feather_build")
        assertEquals("1", result)
    }

    @Test
    fun `local lookup never reads the catalog`() {
        assertNull(lookup(emptyMap()).local("deps.oneconfig"))
    }

    @Test
    fun `unknown key is null`() {
        assertNull(lookup(emptyMap()).find("deps.nothing"))
    }

    @Test
    fun `list lookup prefers the mod toml then the catalog`() {
        assertEquals(listOf("1.21.11"), lookup(emptyMap()).findList("mod.mc_releases"))
        val local = lookup(emptyMap(), mapOf("mod.mc_releases" to listOf("1.21.10", "1.21.11")))
        assertEquals(listOf("1.21.10", "1.21.11"), local.findList("mod.mc_releases"))
    }

    @Test
    fun `mod toml node table wins over its minecraft version table`() {
        val modToml = Catalog.parse(
            """
            deps.fabric_api = "top"

            ["1.21.11"]
            deps.fabric_api = "version"
            deps.oneconfig = "version"

            ["1.21.11-fabric"]
            deps.fabric_api = "node"
            """.trimIndent(),
        )
        val lookup = lookup(emptyMap(), modToml = modToml)
        assertEquals("node", lookup.find("deps.fabric_api"))
        assertEquals("version", lookup.find("deps.oneconfig"))
    }

    @Test
    fun `mod toml tables win over stonecutter and the mod toml top level comes after stonecutter`() {
        val modToml = Catalog.parse(
            """
            deps.junit = "top"

            ["1.21.11"]
            deps.oneconfig = "version"
            """.trimIndent(),
        )
        val stonecutter = mapOf("deps.oneconfig" to "stonecutter", "deps.junit" to "stonecutter")
        val lookup = lookup(stonecutter, modToml = modToml)
        assertEquals("version", lookup.local("deps.oneconfig"))
        assertEquals("stonecutter", lookup.local("deps.junit"))
        assertEquals("top", lookup(emptyMap(), modToml = modToml).local("deps.junit"))
    }

    @Test
    fun `bundled catalog covers every default node`() {
        val catalog = Catalog.default
        for ((node, version) in PolyfrostSettingsExtension.DEFAULT_VERSIONS) {
            val loader = ModLoader.requireNode(node)
            val scopes = PropertyLookup.scopesFor(node, version, loader).toTypedArray()
            assertEquals(loader == ModLoader.ORNITHE, catalog.string("deps.fabric_api", *scopes) == null, node)
            assertEquals(true, catalog.string("deps.fabric_loader", *scopes) != null, node)
            assertEquals(true, catalog.string("mod.mc_compat", *scopes) != null, node)
            assertEquals(true, catalog.list("mod.mc_releases", *scopes)?.isNotEmpty(), node)
        }
        assertEquals("2", catalog.string("deps.feather_build", "1.8.9-ornithe", "1.8.9", "ornithe"))
    }

    @Test
    fun `bundled catalog has a table for every loader`() {
        assertEquals(true, Catalog.default.scopes.containsAll(ModLoader.ids))
    }
}
