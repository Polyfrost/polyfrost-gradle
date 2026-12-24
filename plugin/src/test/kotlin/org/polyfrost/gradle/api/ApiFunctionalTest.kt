package org.polyfrost.gradle.api

import java.io.File
import java.util.jar.JarFile
import java.util.zip.ZipFile
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ApiFunctionalTest {
    @TempDir
    lateinit var dir: File

    @BeforeEach
    fun setUp() {
        dir.resolve("gradle.properties").writeText("org.gradle.jvmargs=-Xmx1g\n")
        dir.resolve("settings.gradle.kts").writeText(
            """
            plugins { id("org.polyfrost.mod.settings") }
            polyfrost { versions("$NODE") }
            """.trimIndent(),
        )
        dir.resolve("stonecutter.gradle.kts").writeText(
            """
            plugins {
                id("dev.kikugie.stonecutter")
                id("org.polyfrost.mod.root")
            }
            stonecutter active "$NODE"
            """.trimIndent(),
        )
        dir.resolve("stonecutter.properties.toml").writeText("mod.id = \"example\"\nmod.name = \"Example\"\nmod.version = \"1.0.0\"\n")
        dir.resolve("build.gradle.kts").writeText(
            """
            import org.polyfrost.gradle.features.api.ApiSetup

            plugins { kotlin("jvm") }

            repositories { mavenCentral() }
            val api = sourceSets.create("api")
            dependencies { "apiImplementation"(kotlin("stdlib")) }
            java { withSourcesJar() }
            tasks.register("polyCheckNode")
            ApiSetup.registerJars(project, "example", remap = false, api)
            ApiSetup.wireClasspaths(project, sourceSets, sourceSets.main.get(), api)
            ApiSetup.configureKotlin(project, sourceSets, api)
            """.trimIndent(),
        )
        dir.resolve("LICENSE.md").writeText("Example license\n")
        dir.resolve("src/main/kotlin").mkdirs()
        dir.resolve("src/main/kotlin/Internal.kt").writeText("package example\n\nclass Internal\n")
        dir.resolve("src/api/kotlin").mkdirs()
        dir.resolve("src/api/kotlin/Api.kt").writeText("package example.api\n\npublic interface Api {\n    public class Nested\n}\n")
    }

    private fun runner(vararg tasks: String) = GradleRunner.create()
        .withProjectDir(dir)
        .withPluginClasspath()
        .withArguments(*tasks.map { if (it.startsWith("--")) it else ":$NODE:$it" }.toTypedArray(), "--configuration-cache", "--isolated-projects", "--no-build-cache", "--stacktrace")

    private fun run(vararg tasks: String) = runner(*tasks).build()

    @Test
    fun `the api jars contain the api and the license but no resources in the sources`() {
        dir.resolve("src/api/resources/assets/example").mkdirs()
        dir.resolve("src/api/resources/assets/example/icon.png").writeText("icon")
        run("apiJar", "apiSourcesJar")
        val entries = dir.resolve("versions/$NODE/build/libs").listFiles().orEmpty().associate { jar ->
            jar.name to ZipFile(jar).use { zip -> zip.entries().asSequence().map { it.name }.toSet() }
        }
        val classes = entries.entries.single { it.key.endsWith("-api.jar") }.value
        val sources = entries.entries.single { it.key.endsWith("-api-sources.jar") }.value
        assertTrue("example/api/Api.class" in classes && "LICENSE.md_example" in classes, classes.toString())
        assertTrue("Api.kt" in sources && "LICENSE.md_example" in sources, sources.toString())
        assertTrue("assets/example/icon.png" in classes && "assets/example/icon.png" !in sources, sources.toString())
    }

    @Test
    fun `mods that use a remapped api have it remapped to their own mappings`() {
        dir.resolve("build.gradle.kts").apply { writeText(readText().replace("remap = false", "remap = true")) }
        run("apiJar")
        val jar = dir.resolve("versions/$NODE/build/devlibs").listFiles().orEmpty().single()
        assertEquals("true", JarFile(jar).use { it.manifest.mainAttributes.getValue("Fabric-Loom-Remap") })
    }

    @Test
    fun `the abi dump lists exactly the api when nothing was compiled before`() {
        run("updateKotlinAbi")
        val dump = dir.resolve("abi/$NODE.api").readText()
        assertTrue("example/api/Api " in dump && "example/api/Api\$Nested" in dump, dump)
        assertFalse("Internal" in dump, dump)

        dir.resolve("versions/$NODE/build").deleteRecursively()
        run("checkKotlinAbi")
    }

    @Test
    fun `only the api has to state its visibility and types`() {
        dir.resolve("src/api/kotlin/Api.kt").writeText("package example.api\n\nobject Api {\n    fun answer() = 42\n}\n")
        val output = runner("compileApiKotlin").buildAndFail().output
        assertTrue("Visibility must be specified in explicit API mode" in output, output)
        assertTrue("Return type must be specified in explicit API mode" in output, output)
    }

    @Test
    fun `the mod can use the internal declarations of its api`() {
        dir.resolve("src/api/kotlin/Api.kt").writeText("package example.api\n\npublic object Api {\n    internal var hook: (() -> Int)? = null\n}\n")
        dir.resolve("src/main/kotlin/Internal.kt").writeText("package example\n\nimport example.api.Api\n\nfun install() {\n    Api.hook = { 42 }\n}\n")
        run("compileKotlin")
    }

    @Test
    fun `publishing the mod publishes its api but not the other publications`() {
        dir.resolve("build.gradle.kts").appendText(
            """

            plugins.apply("maven-publish")
            configure<PublishingExtension> {
                publications.register<MavenPublication>("api") { artifact(tasks.named("apiJar")) }
                publications.register<MavenPublication>("mod")
                repositories.maven(layout.buildDirectory.dir("repo")) { name = "Local" }
            }
            tasks.register("publishMods")
            ApiSetup.publishWithMod(project)
            """.trimIndent(),
        )
        val output = run("publishMods", "--dry-run").output
        assertTrue(":$NODE:publishApiPublicationToLocalRepository SKIPPED" in output, output)
        assertFalse("publishModPublication" in output, output)
    }

    private companion object {
        const val NODE = "26.3-fabric"
    }
}
