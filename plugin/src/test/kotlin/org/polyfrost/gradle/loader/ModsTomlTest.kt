package org.polyfrost.gradle.loader

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.features.loader.ModJsonText
import org.polyfrost.gradle.features.loader.ModsToml
import org.polyfrost.gradle.features.loader.ModsTomlOptions
import org.polyfrost.gradle.features.validation.LoaderEntries
import org.polyfrost.gradle.features.validation.ModJsonTransform

class ModsTomlTest {
    private val modJson = """
        {
            "schemaVersion": 1,
            "id": "polysprint",
            "version": "1.2.0",
            "name": "PolySprint",
            "description": "Toggle sprint and sneak with a \"real\" HUD.",
            "icon": "icon.png",
            "authors": ["Polyfrost", { "name": "Someone" }],
            "contact": { "issues": "https://github.com/Polyfrost/PolySprint/issues", "sources": "https://github.com/Polyfrost/PolySprint" },
            "license": "GPL-3.0-or-later",
            "environment": "client",
            "entrypoints": {
                "client": ["org.polyfrost.polysprint.PolySprintEntrypoint"],
                "oneconfig:config": [{ "adapter": "kotlin", "value": "org.polyfrost.polysprint.Config" }]
            },
            "mixins": ["mixins.polysprint.json", { "config": "mixins.polysprint.client.json", "environment": "client" }],
            "accessWidener": "polysprint.ct",
            "depends": {
                "fabricloader": ">=0.19.3",
                "minecraft": "~26.1",
                "oneconfigv1": ">=1.8.0",
                "fabric-language-kotlin": "*",
                "fabric-api": "*"
            },
            "suggests": { "controlify": "*" },
            "breaks": { "oldmod": "<2.0" }
        }
    """.trimIndent()

    private val neoforge = ModsTomlOptions(ModLoader.NEOFORGE, "26.1.2.130", "[26.1,26.2)", kotlinForForge = "6.5.0", accessTransformer = true)

    @Test
    fun `neoforge metadata carries the mod, its mixins, its access transformer and its dependencies`() {
        val toml = ModsToml.generate(modJson, neoforge)
        assertTrue("modLoader = \"kotlinforforge\"\nloaderVersion = \"[6,)\"\n" in toml, toml)
        assertTrue("license = \"GPL-3.0-or-later\"" in toml, toml)
        assertTrue("modId = \"polysprint\"\nversion = \"1.2.0\"\ndisplayName = \"PolySprint\"" in toml, toml)
        assertTrue("description = \"Toggle sprint and sneak with a \\\"real\\\" HUD.\"" in toml, toml)
        assertTrue("authors = \"Polyfrost, Someone\"" in toml, toml)
        assertTrue("logoFile = \"icon.png\"" in toml, toml)
        assertTrue("displayURL = \"https://github.com/Polyfrost/PolySprint\"" in toml, toml)
        assertTrue("[[mixins]]\nconfig = \"mixins.polysprint.json\"" in toml, toml)
        assertTrue("[[mixins]]\nconfig = \"mixins.polysprint.client.json\"" in toml, toml)
        assertTrue("[[accessTransformers]]\nfile = \"META-INF/accesstransformer.cfg\"" in toml, toml)
        assertTrue("modId = \"neoforge\"\ntype = \"required\"\nversionRange = \"[26.1.2.130,)\"" in toml, toml)
        assertTrue("modId = \"minecraft\"\ntype = \"required\"\nversionRange = \"[26.1,26.2)\"" in toml, toml)
        assertTrue("modId = \"kotlinforforge\"\ntype = \"required\"\nversionRange = \"[6.5.0,)\"" in toml, toml)
        assertTrue("modId = \"oneconfigv1\"\ntype = \"required\"\nversionRange = \"[1.8.0,)\"" in toml, toml)
        assertTrue("modId = \"controlify\"\ntype = \"optional\"\nversionRange = \"[0,)\"" in toml, toml)
        assertTrue("modId = \"oldmod\"\ntype = \"incompatible\"\nversionRange = \"(,2.0)\"" in toml, toml)
        assertTrue("side = \"CLIENT\"" in toml, toml)
        assertTrue("[modproperties.polysprint]\n\"oneconfig:config\" = \"org.polyfrost.polysprint.Config\"" in toml, toml)
        assertFalse("fabric" in toml.substringAfter("[[mods]]").substringBefore("[modproperties"), toml)
    }

    @Test
    fun `forge metadata uses mandatory flags, a client-only marker and no mixin tables`() {
        val forge = ModsTomlOptions(ModLoader.FORGE, "52.1.21", "[1.21.1]")
        val toml = ModsToml.generate(modJson, forge)
        assertTrue("modLoader = \"javafml\"\nloaderVersion = \"[52,)\"\n" in toml, toml)
        assertTrue("clientSideOnly = true" in toml, toml)
        assertTrue("displayTest = \"IGNORE_ALL_VERSION\"" in toml, toml)
        assertTrue("modId = \"forge\"\nmandatory = true\nversionRange = \"[52.1.21,)\"" in toml, toml)
        assertTrue("modId = \"controlify\"\nmandatory = false" in toml, toml)
        assertFalse("[[mixins]]" in toml, toml)
        assertFalse("[[accessTransformers]]" in toml, toml)
        assertFalse("oldmod" in toml, toml)
        assertFalse("type = " in toml, toml)
    }

    @Test
    fun `the mixin list keeps plain and object entries`() {
        assertEquals(listOf("mixins.polysprint.json", "mixins.polysprint.client.json"), ModsToml.mixinConfigs(modJson))
    }

    @Test
    fun `placeholders and the loader plan are applied before conversion`() {
        val source = """{"id": "${'$'}{mod_id}", "mixins": ["a.json"], "depends": {"minecraft": "${'$'}{minecraft_version_range}"}}"""
        val plan = ModJsonTransform.encode(
            ModJsonTransform.plan(
                "neoforge",
                mapOf("neoforge" to LoaderEntries(mixins = listOf("b.json")), "ornithe" to LoaderEntries(mixins = listOf("a.json"))),
            ),
        )
        val prepared = ModJsonText.prepare(source, mapOf("mod_id" to "example", "minecraft_version_range" to "1.21.1"), plan)
        assertEquals(listOf("b.json"), ModsToml.mixinConfigs(prepared))
        assertTrue("\"id\": \"example\"" in prepared, prepared)
    }

    @Test
    fun `a dependency range with no maven form fails with the rule`() {
        val bad = modJson.replace("\">=1.8.0\"", "\"[1.8.0,)\"")
        val error = assertThrows<GradleException> { ModsToml.generate(bad, neoforge) }
        assertTrue(ModsToml.RULE in error.message.orEmpty() && "oneconfigv1" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `a missing license fails`() {
        val bad = modJson.replace("\"license\": \"GPL-3.0-or-later\",", "")
        val error = assertThrows<GradleException> { ModsToml.generate(bad, neoforge) }
        assertTrue("license" in error.message.orEmpty(), error.message)
    }

    @Test
    fun `fabric-only dependencies are recognised`() {
        listOf("fabricloader", "fabric-api", "fabric-language-kotlin", "fabric-resource-loader-v0", "osl-core", "minecraft", "java")
            .forEach { assertTrue(ModsToml.isFabricOnlyDependency(it), it) }
        assertFalse(ModsToml.isFabricOnlyDependency("oneconfigv1"))
    }
}
