package org.polyfrost.gradle.lifecycle

import java.io.File
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.features.ForgePackages
import org.polyfrost.gradle.features.QualityFeature
import org.polyfrost.gradle.features.format.Editorconfig

class LifecycleFunctionalTest {
    @TempDir
    lateinit var dir: File

    private fun project() {
        dir.resolve("gradle.properties").writeText("org.gradle.jvmargs=-Xmx1g\n")
        dir.resolve("settings.gradle.kts").writeText(
            """
            plugins { id("org.polyfrost.mod.settings") }
            polyfrost { versions("1.21.11-fabric", "26.1-fabric", "26.3-fabric") }
            """.trimIndent(),
        )
        dir.resolve("stonecutter.properties.toml").writeText(
            """
            mod.id = "example"
            mod.name = "Example"
            mod.version = "1.0.0"
            """.trimIndent(),
        )
        dir.resolve("stonecutter.gradle.kts").writeText(
            """
            plugins {
                id("dev.kikugie.stonecutter")
                id("org.polyfrost.mod.root")
            }
            stonecutter active "26.1-fabric"
            """.trimIndent(),
        )
        dir.resolve("build.gradle.kts").writeText(
            """
            tasks.register("polyCheckNode")
            tasks.register("polyFixNode")
            """.trimIndent(),
        )
    }

    private fun dryRun(task: String, vararg args: String, env: Map<String, String> = emptyMap()): List<String> {
        val environment = System.getenv().filterKeys { it != "CI" } + env
        return GradleRunner.create()
            .withProjectDir(dir)
            .withPluginClasspath()
            .withEnvironment(environment)
            .withArguments(task, "-m", "--configuration-cache", "--isolated-projects", "--stacktrace", *args)
            .build()
            .output
            .lines()
            .filter { it.endsWith(" SKIPPED") }
            .map { it.removeSuffix(" SKIPPED") }
    }

    private fun run(vararg args: String) = GradleRunner.create()
        .withProjectDir(dir)
        .withPluginClasspath()
        .withEnvironment(System.getenv().filterKeys { it != "CI" && it != "GITHUB_ACTIONS" })
        .withArguments(*args, "--configuration-cache", "--isolated-projects", "--stacktrace")

    private fun wildcardImport() {
        dir.resolve("src/main/kotlin").mkdirs()
        dir.resolve("src/main/kotlin/A.kt").writeText("import java.util.*\n")
    }

    private fun nodeChecks(tasks: List<String>, name: String) = tasks.filter { it.endsWith(":$name") && it.count { c -> c == ':' } == 2 }

    @Test
    fun `polyCheck covers the active node and the source tier by default`() {
        project()
        val tasks = dryRun("polyCheck")
        assertEquals(listOf(":26.1-fabric:polyCheckNode"), nodeChecks(tasks, "polyCheckNode"))
        assertTrue(":polyCheckSource" in tasks, tasks.toString())
        assertTrue(":spotlessKotlinCheck" in tasks, tasks.toString())
        assertTrue(":polyCheckReport" in tasks, tasks.toString())
        assertTrue(":polyCheck" in tasks, tasks.toString())
    }

    @Test
    fun `polyCheck and polyFix run subprojects with the quality plugin`() {
        project()
        dir.resolve("settings.gradle.kts").appendText("\ninclude(\":lib\")\n")
        dir.resolve("lib").mkdirs()
        dir.resolve("lib/build.gradle.kts").writeText("plugins { id(\"org.polyfrost.quality\") }\n")
        assertTrue(":lib:polyCheckNode" in dryRun("polyCheck"))
        assertTrue(":lib:polyFixNode" in dryRun("polyFix"))
    }

    @Test
    fun `configure on demand never leaves out a node's checks`() {
        project()
        dir.resolve("gradle.properties").appendText("org.gradle.internal.isolated-projects.configure-on-demand=tasks\n")
        dir.resolve("settings.gradle.kts").appendText("\ninclude(\":lib\")\n")
        dir.resolve("lib").mkdirs()
        dir.resolve("lib/build.gradle.kts").writeText("plugins { id(\"org.polyfrost.quality\") }\n")
        assertTrue(":lib:polyCheckNode" in dryRun("polyCheck"))
        for (task in listOf(":polyCheck", ":polyCheckSource", ":polyFix")) {
            val output = run(task, "-m").buildAndFail().output
            assertTrue("Run them without a leading colon." in output, output)
        }
    }

    @Test
    fun `polyFix covers the active node and the source fixes by default`() {
        project()
        val tasks = dryRun("polyFix")
        assertEquals(listOf(":26.1-fabric:polyFixNode"), nodeChecks(tasks, "polyFixNode"))
        assertTrue(":spotlessKotlinApply" in tasks, tasks.toString())
        assertFalse(":spotlessKotlinCheck" in tasks, tasks.toString())
    }

    @Test
    fun `the allNodes property covers every node`() {
        project()
        val tasks = dryRun("polyCheck", "-Ppolyfrost.allNodes=true")
        assertEquals(
            listOf(":1.21.11-fabric:polyCheckNode", ":26.1-fabric:polyCheckNode", ":26.3-fabric:polyCheckNode"),
            nodeChecks(tasks, "polyCheckNode").sorted(),
        )
        assertTrue(":polyCheckSource" in tasks, tasks.toString())
    }

    @Test
    fun `CI covers every node`() {
        project()
        val tasks = dryRun("polyCheck", env = mapOf("CI" to "true"))
        assertEquals(
            listOf(":1.21.11-fabric:polyCheckNode", ":26.1-fabric:polyCheckNode", ":26.3-fabric:polyCheckNode"),
            nodeChecks(tasks, "polyCheckNode").sorted(),
        )
        val fixes = dryRun("polyFix", env = mapOf("CI" to "true"))
        assertEquals(3, nodeChecks(fixes, "polyFixNode").size, fixes.toString())
    }

    @Test
    fun `allNodes false keeps the active node only`() {
        project()
        val tasks = dryRun("polyCheck", "-Ppolyfrost.allNodes=false")
        assertEquals(listOf(":26.1-fabric:polyCheckNode"), nodeChecks(tasks, "polyCheckNode"))
    }

    @Test
    fun `the report counts only the checks of this build and is up to date when they found nothing`() {
        project()
        wildcardImport()
        // leaves its problem in build/polyfrost
        run(QualityFeature.WILDCARD_IMPORTS).buildAndFail()
        val output = run(ForgePackages.TASK).build().output
        assertTrue("No problems found." in output, output)
        assertEquals(TaskOutcome.UP_TO_DATE, run(ForgePackages.TASK).build().task(":${PolyCheck.REPORT}")?.outcome)
    }

    @Test
    fun `the report skips the problems of a disabled check`() {
        project()
        wildcardImport()
        run(QualityFeature.WILDCARD_IMPORTS).buildAndFail()
        dir.resolve("stonecutter.gradle.kts").appendText("\ntasks.named(\"${QualityFeature.WILDCARD_IMPORTS}\") { enabled = false }\n")
        val output = run(QualityFeature.WILDCARD_IMPORTS).build().output
        assertTrue("No problems found." in output, output)
    }

    @Test
    fun `every build writes the editorconfig, also with a reused configuration cache`() {
        project()
        val file = dir.resolve(Editorconfig.FILE)
        run("help").build()
        assertEquals(Editorconfig.render(), file.readText())
        file.writeText("root = false\n")
        val output = run("help").build().output
        assertEquals(Editorconfig.render(), file.readText())
        assertTrue("Reusing configuration cache." in output, output)
    }
}
