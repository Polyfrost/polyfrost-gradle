package org.polyfrost.gradle

import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class RootFunctionalTest {
    @TempDir
    lateinit var dir: File

    private fun project(settingsBody: String = "", toml: String = "") {
        dir.resolve("settings.gradle.kts").writeText(
            """
            plugins { id("org.polyfrost.mod.settings") }
            $settingsBody
            """.trimIndent(),
        )
        dir.resolve("stonecutter.properties.toml").writeText(
            """
            mod.id = "example"
            mod.name = "Example"
            mod.group = "org.polyfrost"
            mod.version = "1.0.0"
            $toml
            """.trimIndent(),
        )
        dir.resolve("stonecutter.gradle.kts").writeText(
            """
            plugins {
                id("dev.kikugie.stonecutter")
                id("org.polyfrost.mod.root")
            }
            stonecutter active "26.3-fabric"
            """.trimIndent(),
        )
        dir.resolve("build.gradle.kts").writeText("")
    }

    private fun runner(vararg args: String) = GradleRunner.create()
        .withProjectDir(dir)
        .withPluginClasspath()
        .withArguments(*args, "--configuration-cache", "--isolated-projects", "--stacktrace")

    @Test
    fun `printVersions prints the default node list as json`() {
        project()
        val output = runner("printVersions", "-q").build().output.trim()
        assertEquals(
            """["1.8.9-ornithe","1.21.1-fabric","1.21.11-fabric","26.1-fabric","26.2-fabric","26.3-fabric","26.4-fabric"]""",
            output.lines().last(),
        )
    }

    @Test
    fun `settings polyfrost block overrides the version list`() {
        project(settingsBody = """polyfrost { versions(mapOf("1.21.11-fabric" to "1.21.11", "26.3-fabric" to "26.3")) }""")
        val output = runner("printVersions", "-q").build().output.trim()
        assertEquals("""["1.21.11-fabric","26.3-fabric"]""", output.lines().last())
    }

    @Test
    fun `root project name comes from mod name`() {
        project()
        val output = runner("properties", "-q").build().output
        assertTrue(output.lines().any { it.trim() == "name: Example" }, output)
    }

    @Test
    fun `the root plugin fails without the settings plugin`() {
        project()
        dir.resolve("settings.gradle.kts").writeText(
            """
            plugins {
                id("org.polyfrost.mod.settings") apply false
                id("dev.kikugie.stonecutter")
            }
            stonecutter { create(rootProject) { version("26.3-fabric", "26.3") } }
            """.trimIndent(),
        )
        val output = runner("printVersions").buildAndFail().output
        assertTrue(output.contains("Apply id(\"org.polyfrost.mod.settings\") in settings.gradle.kts first."), output)
    }

    @Test
    fun `a pinned loomx loom version fails with a fix`() {
        project(toml = """loomx.loom_version = "1.19-SNAPSHOT"""")
        val output = runner("printVersions").buildAndFail().output
        assertTrue(output.contains("Remove loomx.loom_version"), output)
    }
}
