package org.polyfrost.gradle.publish

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.polyfrost.gradle.features.publish.ReleaseNames

class ReleaseNamesTest {
    private val values = mapOf(
        "name" to "PolySprint",
        "version" to "1.3.5",
        "loader" to "Fabric",
        "loaderId" to "fabric",
        "minecraft" to "1.21.11",
        "mc" to "1.21.11",
    )

    @Test
    fun `the defaults name the mod, loader and game version and keep version numbers unique per file`() {
        assertEquals("PolySprint 1.3.5 (Fabric 1.21.11)", ReleaseNames.render(ReleaseNames.DEFAULT_NAME, values, "displayName"))
        assertEquals("1.3.5+1.21.11-fabric", ReleaseNames.render(ReleaseNames.DEFAULT_VERSION, values, "versionNumber"))
    }

    @Test
    fun `several game versions become a range from the oldest to the newest`() {
        assertEquals("26.1-26.1.2", ReleaseNames.minecraftLabel(listOf("26.1.2", "26.1", "26.1.1"), "26.1"))
        assertEquals("1.21.11", ReleaseNames.minecraftLabel(listOf("1.21.11"), "1.21.11"))
        assertEquals("26.3", ReleaseNames.minecraftLabel(emptyList(), "26.3"))
        assertEquals("1.21.9-1.21.10", ReleaseNames.minecraftLabel(listOf("1.21.10", "1.21.9"), "1.21.10"))
    }

    @Test
    fun `an unknown token fails with the rule and the list of tokens`() {
        val error = assertThrows<GradleException> { ReleaseNames.render("{name} {verison}", values, "displayName") }
        val message = error.message.orEmpty()
        assertTrue(ReleaseNames.RULE in message && "{verison}" in message && "{minecraft}" in message, message)
    }

    @Test
    fun `a template that renders to nothing fails`() {
        assertThrows<GradleException> { ReleaseNames.render("   ", values, "versionNumber") }
    }
}
