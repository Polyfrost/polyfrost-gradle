package org.polyfrost.gradle.publish

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.publish.ReleaseFixture.Companion.REFUSED_MODRINTH
import org.polyfrost.gradle.publish.ReleaseFixture.Companion.TOKEN
import org.polyfrost.gradle.publish.ReleaseFixture.Companion.mavenNode
import org.polyfrost.gradle.publish.ReleaseFixture.Companion.withRepository

class StandaloneReleaseFunctionalTest {
    @TempDir
    lateinit var root: File

    private lateinit var fixture: ReleaseFixture

    @BeforeEach
    fun setUp() {
        fixture = ReleaseFixture(root)
    }

    private fun assertDryRelease(output: String) {
        val tasks = Regex("> Task (\\S+)").findAll(output).map { it.groupValues[1] }.distinct().toList()
        fun assertOrder(vararg paths: String) = assertEquals(paths.toList(), tasks.filter { it in paths }, output)
        assertOrder(":releasePreflight", ":minecraft:26.1:publishModrinth", ":minecraft:26.3:publishModrinth", ":tagRelease", ":publishGithub")
        assertOrder(":tagRelease", ":publishGithub", ":minecraft:26.3:publishGithub")
        assertTrue(output.contains("Display name: Example 1.0.0 (Fabric 26.1)"), output)
        assertTrue(output.substringAfter("> Task :minecraft:26.3:publishGithub").contains("- Fixed the sprint toggle"), output)
        assertTrue(output.contains(":minecraft:26.3:publishModrinth is a dry run"), output)
        assertNull(fixture.gitOrNull("rev-parse", "-q", "--verify", "refs/tags/v1.0.0"))
    }

    @Test
    fun `a dry run uploads every node in order, also from the configuration cache`() {
        fixture.setUpStandalone(github = "Polyfrost/Example")
        repeat(2) { run ->
            val output = fixture.runner("publishMods", "tagRelease").build().output
            assertDryRelease(output)
            assertEquals(run == 1, output.contains("Reusing configuration cache"), output)
        }
    }

    @Test
    fun `the settings hook is optional without isolated projects`() {
        fixture.setUpStandalone(github = "Polyfrost/Example", hook = false)
        assertDryRelease(fixture.runnerWithoutIsolation("publishMods", "tagRelease").build().output)
    }

    @Test
    fun `isolated projects need the settings hook`() {
        fixture.setUpStandalone(hook = false)
        val output = fixture.runner("releasePreflight").buildAndFail().output
        assertTrue(output.contains(ReleaseFixture.HOOK), output)
        assertTrue(output.contains(":library"), output)
    }

    @Test
    fun `the controller runs its nodes' uploads and fills in the missing ones`() {
        fixture.setUpStandalone()
        val output = fixture.runner(":minecraft:publishMods", ":minecraft:26.2:publishModrinth", "-m").build().output
        listOf("26.1:publishModrinth", "26.2:publishModrinth", "26.2:publishMods", "26.3:publishModrinth", "publishMods").forEach {
            assertTrue(output.contains(":minecraft:$it SKIPPED"), output)
        }
    }

    @Test
    fun `a library's failed upload leaves no tag, also from the configuration cache`() {
        withRepository { url ->
            fixture.setUpStandalone(libraryScript = mavenNode(url))
            fixture.runner("tagRelease", "publish", TOKEN, "--continue").build()
            assertEquals("v1.0.0", fixture.remoteGit("tag", "--list"))
            fixture.git("tag", "-d", "v1.0.0")
            fixture.remoteGit("tag", "-d", "v1.0.0")
        }
        val output = fixture.runner("tagRelease", "publish", TOKEN, "--continue").buildAndFail().output
        assertTrue(output.contains("Reusing configuration cache"), output)
        assertTrue(output.contains("[polyfrost:release.publish-failed]"), output)
        assertTrue(output.contains(":library:publishLibPublicationToFixtureRepository"), output)
        assertEquals("", fixture.remoteGit("tag", "--list"))
    }

    @Test
    fun `a library's live upload makes the preflight strict`() = withRepository { url ->
        fixture.setUpStandalone(libraryScript = mavenNode(url))
        fixture.dir.resolve("README.md").writeText("Dirty\n")
        val output = fixture.runner("publish").buildAndFail().output
        assertTrue(output.contains("Release preflight for v1.0.0 failed"), output)
        assertTrue(output.contains("[polyfrost:release.dirty-tree]"), output)
    }

    @Test
    fun `the root's own uploads stay live and make no GitHub release`() {
        fixture.setUpStandalone(
            github = "Polyfrost/Example",
            rootScript = """
                apply(plugin = "me.modmuss50.mod-publish-plugin")
                configure<me.modmuss50.mpp.ModPublishExtension> {
                    file = file("CHANGELOG.md")
                    displayName = "Example"
                    modLoaders.add("fabric")
                    $REFUSED_MODRINTH
                }
                tasks.matching { it.name == "publishGithub" }.configureEach { doFirst { error("never reach GitHub") } }
            """.trimIndent(),
        )
        fixture.dir.resolve("minecraft/build.gradle.kts").writeText("")
        fixture.commitAll("Upload from the root")
        fixture.git("push", "-q", "origin", "main")
        val output = fixture.runner("publishMods", "--continue").buildAndFail().output
        assertTrue(output.contains("Release preflight for v1.0.0 passed"), output)
        assertTrue(output.contains("> Task :publishModrinth FAILED"), output)
        assertTrue(output.contains("> Task :publishGithub SKIPPED"), output)
        assertFalse(output.contains("Dry run"), output)
    }
}
