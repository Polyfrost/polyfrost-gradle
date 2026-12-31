package org.polyfrost.gradle.publish

import java.io.File
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.publish.ReleaseFixture.Companion.TOKEN
import org.polyfrost.gradle.publish.ReleaseFixture.Companion.mavenNode

class PartialReleaseFunctionalTest {
    // the uploads to CurseForge are recorded in TestKit's Gradle home, which outlives the test
    private val curseforgeId = Random.nextInt(1, Int.MAX_VALUE).toString()
    private val jars = listOf("example-1.0.0+26.1.jar", "example-1.0.0+26.3.jar")
    private val nodeScript = """
        version = "1.0.0+${'$'}name"
        base.archivesName = "example"
        extensions.configure<org.polyfrost.gradle.PolyfrostStandaloneExtension> { publishing { versionNumber = "{mc}-{version}" } }
    """.trimIndent()

    @Test
    fun `platforms without a token are skipped, and running again uploads only what is missing`(@TempDir root: File) = FakePlatforms().use { platforms ->
        val fixture = ReleaseFixture(root)
        fixture.setUpStandalone(
            github = "Polyfrost/Example",
            curseforge = curseforgeId,
            rootScript = platforms.script,
            libraryScript = mavenNode("${platforms.url}/maven/releases"),
            nodeScript = "$nodeScript\n${platforms.script}",
        )
        fun release(vararg tokens: String): String = fixture.runner("publishMods", "publish", "tagRelease", TOKEN, *tokens).build().output
        val curseforgeToken = "-Ppolyfrost.curseforge.token=fake-token"
        val githubToken = "-Ppolyfrost.github.token=fake-token"

        platforms.modrinthReadable = false
        val first = release()
        assertTrue(first.contains("warning: Could not check whether example-1.0.0+26.1.jar is already on Modrinth"), first)
        assertTrue(first.contains("warning: [polyfrost:publish.missing-token] CurseForge is skipped because the Gradle property polyfrost.curseforge.token is not set."), first)
        assertTrue(first.contains("warning: [polyfrost:publish.missing-token] GitHub is skipped because the Gradle property polyfrost.github.token is not set and gh isn't logged in."), first)
        assertTrue(first.contains("> Task :minecraft:26.1:publishCurseforge SKIPPED"), first)
        assertEquals(jars, platforms.modrinth.sorted(), first)
        assertEquals("v1.0.0", fixture.remoteGit("tag", "--list"))
        val mavenFiles = platforms.maven.size
        assertTrue(mavenFiles > 0, first)

        // the public file list of CurseForge can't be read, which must not stop the upload
        platforms.modrinthReadable = true
        val second = release(curseforgeToken)
        assertTrue(second.contains("Skipping :minecraft:26.1:publishModrinth: example-1.0.0+26.1.jar is already on Modrinth."), second)
        assertTrue(second.contains("Skipping :library:publishLibPublicationToFixtureRepository"), second)
        assertTrue(second.contains("warning: Could not check whether example-1.0.0+26.1.jar is already on CurseForge"), second)
        assertEquals(jars, platforms.modrinth.sorted(), second)
        assertEquals(jars, platforms.curseforge.sorted(), second)
        assertEquals(mavenFiles, platforms.maven.size, second)

        // the files are still under review, so only this machine knows about them
        platforms.curseforgeApproved = false
        val third = release(curseforgeToken, githubToken)
        assertTrue(third.contains("Skipping :minecraft:26.1:publishCurseforge"), third)
        assertEquals(jars, platforms.curseforge.sorted(), third)
        assertEquals(jars, platforms.github.sorted(), third)
        assertFalse(third.contains("[polyfrost:publish.missing-token]"), third)

        // another machine finds them once they're public
        platforms.curseforgeApproved = true
        val record = File(checkNotNull(Regex("listed in (\\S+)").find(third)) { third }.groupValues[1])
        record.writeText(record.readLines().filterNot { it.startsWith("$curseforgeId ") }.joinToString("") { "$it\n" })
        val fourth = release(curseforgeToken, githubToken)
        assertTrue(fourth.contains("Reusing configuration cache"), fourth)
        assertTrue(fourth.contains("Skipping :minecraft:26.1:publishCurseforge: example-1.0.0+26.1.jar is already on CurseForge."), fourth)
        assertTrue(fourth.contains("Skipping :minecraft:26.1:publishGithub: example-1.0.0+26.1.jar is already on GitHub."), fourth)
        assertEquals(jars, platforms.curseforge.sorted(), fourth)
        assertEquals(jars, platforms.github.sorted(), fourth)
        assertEquals(1, platforms.githubReleases, fourth)

        // an upload to GitHub that broke off leaves an empty file behind
        platforms.githubBroken = true
        val fifth = release(curseforgeToken, githubToken)
        assertEquals(jars.size * 2, platforms.github.size, fifth)
    }

    @Test
    fun `the gh login publishes the GitHub release, and a refused one fails after every other upload`(@TempDir root: File) = FakePlatforms().use { platforms ->
        assumeTrue(runCatching { ProcessBuilder("gh", "--version").start().waitFor() }.getOrNull() == 0, "needs gh")
        val fixture = ReleaseFixture(root)
        fixture.setUpStandalone(
            github = "Polyfrost/Example",
            rootScript = platforms.script,
            libraryScript = mavenNode("${platforms.url}/maven/releases"),
            nodeScript = "$nodeScript\n${platforms.script}",
        )
        fun release() = fixture.runner("publishMods", "publish", TOKEN).withEnvironment(fixture.env + ("GH_TOKEN" to "fake-token"))

        platforms.githubWritable = false
        val refused = release().buildAndFail().output
        assertTrue(refused.contains("> Task :publishGithub FAILED"), refused)
        assertEquals(jars, platforms.modrinth.sorted(), refused)
        assertTrue(platforms.maven.isNotEmpty(), refused)

        platforms.githubWritable = true
        val finished = release().build().output
        assertEquals(jars, platforms.github.sorted(), finished)
        assertEquals(jars, platforms.modrinth.sorted(), finished)
        assertFalse((refused + finished).contains("fake-token"), finished)
    }

    @Test
    fun `a build that skips every upload makes no tag`(@TempDir root: File) = FakePlatforms().use { platforms ->
        val fixture = ReleaseFixture(root)
        fixture.setUpStandalone(curseforge = curseforgeId, nodeScript = platforms.script)
        val output = fixture.runner(":minecraft:26.1:publishCurseforge", "tagRelease", TOKEN).build().output
        assertTrue(output.contains("Skipping tag v1.0.0"), output)
        assertEquals("", fixture.remoteGit("tag", "--list"))

        fixture.dir.resolve("README.md").writeText("Dirty\n")
        val dirty = fixture.runner(":minecraft:26.1:publishCurseforge", TOKEN).build().output
        assertTrue(dirty.contains("warning: [polyfrost:publish.missing-token]"), dirty)
        assertTrue(dirty.contains("warning: [polyfrost:release.dirty-tree]"), dirty)
    }
}
