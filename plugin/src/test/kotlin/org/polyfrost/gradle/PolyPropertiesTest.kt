package org.polyfrost.gradle

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.polyfrost.gradle.features.publish.PolyfrostMaven
import org.polyfrost.gradle.features.publish.PublishTargets

class PolyPropertiesTest {
    private val warnings = mutableListOf<String>()

    private fun properties(namespace: String?, vararg values: Pair<String, String>, env: Map<String, String> = emptyMap()) =
        PolyProperties(PolyProperties.namespace(namespace), mapOf(*values)::get, env::get, warnings::add)

    @Test
    fun `without a namespace only polyfrost keys are read`() {
        val props = properties(null, "polyfrost.allNodes" to "true", "acme.allNodes" to "false")
        assertEquals("true", props["polyfrost.allNodes"])
        assertEquals("polyfrost.allNodes", props.key("polyfrost.allNodes"))
        assertTrue(warnings.isEmpty(), warnings.joinToString())
    }

    @Test
    fun `a namespace reads the namespaced key`() {
        val props = properties("acme", "acme.publish.dryRun" to "true")
        assertEquals("true", props[PublishTargets.DRY_RUN_PROPERTY])
        assertEquals("acme.publish.dryRun", props.key(PublishTargets.DRY_RUN_PROPERTY))
    }

    @Test
    fun `a polyfrost flag in a namespaced build is ignored with a warning naming the key to use`() {
        val props = properties("acme", "polyfrost.lint.warnOnly" to "true")
        assertNull(props["polyfrost.lint.warnOnly"])
        assertTrue(warnings.single().contains("acme.lint.warnOnly"), warnings.joinToString())
    }

    @Test
    fun `the namespaced key is read even when the polyfrost key is set too`() {
        val props = properties("acme", "polyfrost.allNodes" to "false", "acme.allNodes" to "true")
        assertEquals("true", props["polyfrost.allNodes"])
        assertEquals(1, warnings.size)
    }

    @Test
    fun `only a namespaced build without a group has no default group`() {
        assertEquals("org.polyfrost", properties(null).defaultGroup)
        assertEquals("dev.acme", properties("acme", "acme.group" to " dev.acme ").defaultGroup)
        assertNull(properties("acme").defaultGroup)
    }

    @Test
    fun `polyfrost credentials in a namespaced build are ignored without a warning`() {
        val props = properties(
            "acme",
            PublishTargets.MODRINTH_TOKEN to "polyfrost-token",
            PolyfrostMaven.USERNAME to "polyfrost-user",
            PolyfrostMaven.URL_PROPERTY to "https://repo.polyfrost.org/private",
            PolyfrostMaven.BASE_PROPERTY to "https://repo.polyfrost.org",
        )
        assertNull(props[PublishTargets.MODRINTH_TOKEN])
        assertNull(props[PolyfrostMaven.USERNAME])
        assertNull(props[PolyfrostMaven.URL_PROPERTY])
        assertNull(props[PolyfrostMaven.BASE_PROPERTY])
        assertEquals("acme.modrinth.token", props.key(PublishTargets.MODRINTH_TOKEN))
        assertTrue(warnings.isEmpty(), warnings.joinToString())
    }

    @Test
    fun `keys outside the polyfrost prefix are not namespaced`() {
        val props = properties("acme", "autoWorld" to "test", "acme.autoWorld" to "other")
        assertEquals("test", props["autoWorld"])
    }

    @Test
    fun `the polyfrost namespace and a blank value mean no namespace`() {
        assertNull(PolyProperties.namespace("polyfrost"))
        assertNull(PolyProperties.namespace("  "))
        assertNull(PolyProperties.namespace(null))
        assertEquals("acme", PolyProperties.namespace(" acme "))
        assertEquals("my-org.mods", PolyProperties.namespace("my-org.mods"))
    }

    @Test
    fun `an invalid namespace fails`() {
        assertThrows<GradleException> { PolyProperties.namespace("acme.") }
        assertThrows<GradleException> { PolyProperties.namespace("1abc") }
        assertThrows<GradleException> { PolyProperties.namespace("has space") }
    }

    @Test
    fun `environment variables follow the namespace and never fall back`() {
        assertEquals("POLYFROST_BETA", properties(null).envName("BETA"))
        assertEquals("MY_ORG_MODS_BETA", properties("my-org.mods").envName("BETA"))

        val props = properties("acme", env = mapOf("POLYFROST_BETA" to "true"))
        assertNull(props.env("BETA"))
        assertTrue(warnings.single().contains("ACME_BETA"), warnings.joinToString())
    }

    @Test
    fun `a false polyfrost environment variable is ignored quietly`() {
        val props = properties("acme", env = mapOf("POLYFROST_BETA" to "false", "ACME_BETA" to "true"))
        assertEquals("true", props.env("BETA"))
        assertTrue(warnings.isEmpty(), warnings.joinToString())
    }

    @Test
    fun `maven urls come from the url, then the base, then repo polyfrost org without a namespace`() {
        assertEquals("https://repo.polyfrost.org/releases", PolyfrostMaven.url(properties(null)))
        assertEquals("https://repo.polyfrost.org/snapshots", PolyfrostMaven.url(properties(null), "snapshots"))
        assertEquals("https://maven.example.com/releases", PolyfrostMaven.url(properties("acme", "acme.maven.base" to "https://maven.example.com/")))
        assertEquals("file:/tmp/repo", PolyfrostMaven.url(properties("acme", "acme.maven.url" to "file:/tmp/repo", "acme.maven.base" to "https://x"), "snapshots"))
        assertNull(PolyfrostMaven.url(properties("acme")))
    }

    @Test
    fun `publish targets name the namespaced token that is missing`() {
        val props = properties("acme", PublishTargets.MODRINTH_TOKEN to "polyfrost-token")
        val targets = PublishTargets.resolve(
            mapOf("publish.modrinth" to "abc", "publish.curseforge" to "", "publish.github" to "")::get,
            props::get,
            false,
            null,
            props::key,
        )
        assertNull(targets.modrinth.token)
        assertEquals(listOf("the Gradle property acme.modrinth.token is not set"), targets.reasons)
    }
}
