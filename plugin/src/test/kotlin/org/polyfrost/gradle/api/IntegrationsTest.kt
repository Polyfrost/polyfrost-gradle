package org.polyfrost.gradle.api

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.polyfrost.gradle.features.api.IntegrationDependencies
import org.polyfrost.gradle.features.api.Integrations

class IntegrationsTest {
    @Test
    fun `an integration resolves the api and the full mod at the toml version`() {
        val toml = mapOf("integration.polynametag" to "1.2.0")
        val deps = Integrations.resolve(mapOf("polynametag" to true), "1.21.11", "fabric", version = toml::get)
        assertEquals(
            listOf(
                IntegrationDependencies(
                    "polynametag",
                    true,
                    "org.polyfrost:polynametag-api-1.21.11-fabric:1.2.0",
                    "maven.modrinth:polynametag:1.2.0+1.21.11-fabric",
                ),
            ),
            deps,
        )
    }

    @Test
    fun `ornithe nodes use the ornithe loader for the api and the mod`() {
        val deps = Integrations.resolve(mapOf("evergreenhud" to false), "1.8.9", "ornithe") { "2.0.0" }
        assertEquals("org.polyfrost:evergreenhud-api-1.8.9-ornithe:2.0.0", deps.single().api)
        assertEquals("maven.modrinth:evergreenhud:2.0.0+1.8.9-ornithe", deps.single().mod)
    }

    @Test
    fun `a missing version names every missing key and how to add it`() {
        val toml = mapOf("integration.polynametag" to "1.2.0")
        val error = assertThrows<GradleException> {
            Integrations.resolve(mapOf("polynametag" to true, "evergreenhud" to true, "chatting" to false), "26.3", "fabric", version = toml::get)
        }
        val message = error.message.orEmpty()
        assertTrue(message.contains("[polyfrost:api.integration-version]"), message)
        assertTrue(message.contains("integration.evergreenhud, integration.chatting"), message)
        assertTrue(message.contains("integration.chatting = \"<version>\""), message)
        assertTrue(message.contains("[\"26.3\"]"), message)
    }

    @Test
    fun `a blank version counts as missing`() {
        assertThrows<GradleException> {
            Integrations.resolve(mapOf("polynametag" to true), "26.3", "fabric") { "  " }
        }
    }

    @Test
    fun `no integrations resolve to nothing without reading the toml`() {
        val deps = Integrations.resolve(emptyMap(), "26.3", "fabric") { error("read $it") }
        assertTrue(deps.isEmpty())
    }

    @Test
    fun `an integration uses its own group, else the build's default group`() {
        val deps = Integrations.resolve(
            mapOf("examplemod" to true, "polynametag" to true),
            "26.3",
            "fabric",
            groups = mapOf("polynametag" to "org.polyfrost"),
            defaultGroup = { "com.example" },
        ) { "1.0.0" }
        assertEquals("com.example:examplemod-api-26.3-fabric:1.0.0", deps.first { it.modId == "examplemod" }.api)
        assertEquals("org.polyfrost:polynametag-api-26.3-fabric:1.0.0", deps.first { it.modId == "polynametag" }.api)
    }

    @Test
    fun `the default group is only asked for when an integration needs it`() {
        val deps = Integrations.resolve(mapOf("polynametag" to true), "26.3", "fabric", mapOf("polynametag" to "org.polyfrost"), defaultGroup = { error("asked") }) { "1.0.0" }
        assertEquals("org.polyfrost:polynametag-api-26.3-fabric:1.0.0", deps.single().api)
    }

    @Test
    fun `another slug is used on Modrinth, and without one the full mod comes from Maven`() {
        val deps = Integrations.resolve(
            mapOf("polyhitbox" to true, "examplemod" to true),
            "26.3",
            "fabric",
            slugs = mapOf("polyhitbox" to "hitbox", "examplemod" to ""),
        ) { "1.0.0" }
        assertEquals("maven.modrinth:hitbox:1.0.0+26.3-fabric", deps.first { it.modId == "polyhitbox" }.mod)
        assertEquals("org.polyfrost:examplemod-26.3-fabric:1.0.0", deps.first { it.modId == "examplemod" }.mod)
    }
}
