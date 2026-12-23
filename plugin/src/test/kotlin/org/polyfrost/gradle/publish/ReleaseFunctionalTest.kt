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

class ReleaseFunctionalTest {
    @TempDir
    lateinit var root: File

    private lateinit var fixture: ReleaseFixture

    @BeforeEach
    fun setUp() {
        fixture = ReleaseFixture(root)
    }

    private fun remoteTags(): List<String> = fixture.remoteGit("tag", "--list").lines().filter(String::isNotBlank)

    private fun localTag(name: String): String? = fixture.gitOrNull("rev-parse", "-q", "--verify", "refs/tags/$name^{commit}")

    private fun head(): String = fixture.git("rev-parse", "HEAD")

    @Test
    fun `preflight passes on a clean pushed release commit`() {
        fixture.setUp()
        fixture.runner("releasePreflight", TOKEN).build()
    }

    @Test
    fun `preflight fails on a dirty tree`() {
        fixture.setUp()
        fixture.dir.resolve("src/main/java/example/Example.java").appendText("\n")
        val output = fixture.runner("releasePreflight", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.dirty-tree]"), output)
        assertTrue(output.contains("src/main/java/example/Example.java"), output)
    }

    @Test
    fun `preflight fails when HEAD is not on the default branch of origin`() {
        fixture.setUp()
        fixture.dir.resolve("README.md").writeText("Local only\n")
        fixture.commitAll("Not pushed")
        val output = fixture.runner("releasePreflight", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.not-on-default]"), output)
        assertTrue(output.contains("origin/main"), output)
    }

    @Test
    fun `preflight finds the default branch without origin HEAD`() {
        fixture.setUp()
        fixture.git("remote", "set-head", "origin", "-d")
        fixture.runner("releasePreflight", TOKEN).build()
    }

    @Test
    fun `preflight fails when the tag points at another commit`() {
        fixture.setUp()
        fixture.git("tag", "-a", "v1.0.0", "-m", "old")
        fixture.dir.resolve("README.md").writeText("More\n")
        fixture.commitAll("After tag")
        fixture.git("push", "-q", "origin", "main")
        val output = fixture.runner("releasePreflight", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.tag-taken]"), output)
        assertTrue(output.contains("v1.0.0"), output)
    }

    @Test
    fun `preflight passes when the tag already points at HEAD`() {
        fixture.setUp()
        fixture.git("tag", "-a", "v1.0.0", "-m", "same")
        fixture.runner("releasePreflight", TOKEN).build()
    }

    @Test
    fun `preflight fails when the version has no changelog section`() {
        fixture.setUp(version = "1.1.0")
        val output = fixture.runner("releasePreflight", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.missing-section]"), output)
        assertTrue(output.contains("## [1.1.0] - "), output)
    }

    @Test
    fun `preflight fails when the version section is undated`() {
        fixture.setUp(changelog = ReleaseFixture.CHANGELOG.replace("## [1.0.0] - 2026-11-20", "## [1.0.0]"))
        val output = fixture.runner("releasePreflight", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.missing-section]"), output)
        assertTrue(output.contains("date"), output)
    }

    @Test
    fun `preflight fails when the version section is empty`() {
        fixture.setUp(changelog = ReleaseFixture.CHANGELOG.replace("### Fixed\n\n- Fixed the sprint toggle\n\n", ""))
        val output = fixture.runner("releasePreflight", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.missing-section]"), output)
        assertTrue(output.contains("empty"), output)
    }

    @Test
    fun `preflight only warns on a dry run`() {
        fixture.setUp(version = "1.1.0")
        fixture.dir.resolve("README.md").writeText("Dirty\n")
        val output = fixture.runner("releasePreflight", TOKEN, "-Ppolyfrost.publish.dryRun=true").build().output
        assertTrue(output.contains("[polyfrost:release.dirty-tree]"), output)
        assertTrue(output.contains("[polyfrost:release.missing-section]"), output)
        assertTrue(output.contains("dry run"), output)
    }

    @Test
    fun `a missing token makes the preflight a dry run`() {
        fixture.setUp()
        fixture.dir.resolve("README.md").writeText("Dirty\n")
        val output = fixture.runner("releasePreflight").build().output
        assertTrue(output.contains("polyfrost.modrinth.token"), output)
    }

    @Test
    fun `tagRelease creates an annotated tag with the section and pushes only that tag`() {
        fixture.setUp()
        fixture.git("tag", "local-only")
        fixture.git("checkout", "-q", "-b", "side")
        fixture.git("checkout", "-q", "main")
        fixture.runner("tagRelease", TOKEN).build()

        assertEquals("tag", fixture.git("cat-file", "-t", "v1.0.0"))
        assertEquals("<test@example.com>", fixture.git("for-each-ref", "--format=%(taggeremail)", "refs/tags/v1.0.0"))
        assertEquals(head(), localTag("v1.0.0"))
        val message = fixture.git("tag", "-l", "--format=%(contents)", "v1.0.0")
        assertEquals("### Fixed\n\n- Fixed the sprint toggle", message.trim())
        assertEquals(listOf("v1.0.0"), remoteTags())
        assertEquals(head(), fixture.remoteGit("rev-parse", "v1.0.0^{commit}"))
        assertNull(runCatching { fixture.remoteGit("rev-parse", "-q", "--verify", "refs/heads/side") }.getOrNull())
    }

    @Test
    fun `tagRelease is idempotent when the tag is already at HEAD`() {
        fixture.setUp()
        fixture.runner("tagRelease", TOKEN).build()
        val first = fixture.git("rev-parse", "v1.0.0")
        val output = fixture.runner("tagRelease", TOKEN).build().output
        assertEquals(first, fixture.git("rev-parse", "v1.0.0"))
        assertTrue(output.contains("already"), output)
        assertEquals(listOf("v1.0.0"), remoteTags())
    }

    @Test
    fun `tagRelease pushes an existing local tag at HEAD that the remote lacks`() {
        fixture.setUp()
        fixture.runner("tagRelease", TOKEN, "-Ppolyfrost.release.noPush").build()
        assertEquals(emptyList<String>(), remoteTags())
        fixture.runner("tagRelease", TOKEN).build()
        assertEquals(listOf("v1.0.0"), remoteTags())
    }

    @Test
    fun `tagRelease is skipped on a dry run`() {
        fixture.setUp()
        val output = fixture.runner("tagRelease", TOKEN, "-Ppolyfrost.publish.dryRun=true").build().output
        assertNull(localTag("v1.0.0"))
        assertEquals(emptyList<String>(), remoteTags())
        assertTrue(output.contains("v1.0.0"), output)
        assertTrue(output.contains("dry run"), output)
    }

    @Test
    fun `tagRelease is skipped when the publish is a dry run because a token is missing`() {
        fixture.setUp()
        fixture.runner("tagRelease").build()
        assertNull(localTag("v1.0.0"))
    }

    @Test
    fun `tagRelease never pushes when release push is false`() {
        fixture.setUp(rootScript = "polyfrost { release { push = false } }")
        fixture.runner("tagRelease", TOKEN).build()
        assertEquals(head(), localTag("v1.0.0"))
        assertEquals(emptyList<String>(), remoteTags())
    }

    @Test
    fun `tagRelease never pushes with the noPush property`() {
        fixture.setUp()
        fixture.runner("tagRelease", TOKEN, "-Ppolyfrost.release.noPush").build()
        assertEquals(head(), localTag("v1.0.0"))
        assertEquals(emptyList<String>(), remoteTags())
    }

    @Test
    fun `tagRelease fails when the tag points at another commit`() {
        fixture.setUp()
        fixture.git("tag", "-a", "v1.0.0", "-m", "old")
        val tagged = head()
        fixture.dir.resolve("README.md").writeText("More\n")
        fixture.commitAll("After tag")
        val output = fixture.runner("tagRelease", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.tag-taken]"), output)
        assertEquals(tagged, localTag("v1.0.0"))
        assertFalse(remoteTags().contains("v1.0.0"))
    }

    @Test
    fun `tagRelease runs after the preflight`() {
        fixture.setUp()
        val output = fixture.runner("tagRelease", "releasePreflight", TOKEN, "-m").build().output
        val preflight = output.indexOf(":releasePreflight SKIPPED")
        val tag = output.indexOf(":tagRelease SKIPPED")
        assertTrue(preflight in 0 until tag, output)
    }

    @Test
    fun `preflight refuses a beta build`() {
        fixture.setUp()
        val output = fixture.runner("releasePreflight", TOKEN, "-Ppolyfrost.beta=true").buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.beta-build]"), output)
    }

    @Test
    fun `a beta build only warns on a dry run`() {
        fixture.setUp()
        val output = fixture.runner("releasePreflight", TOKEN, "-Ppolyfrost.beta=true", "-Ppolyfrost.publish.dryRun=true").build().output
        assertTrue(output.contains("warning: [polyfrost:release.beta-build]"), output)
    }

    @Test
    fun `tagRelease refuses a beta build and leaves no tag`() {
        fixture.setUp()
        val output = fixture.runner("tagRelease", TOKEN, "-Ppolyfrost.beta=true").buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.beta-build]"), output)
        assertNull(localTag("v1.0.0"))
        assertEquals(emptyList<String>(), remoteTags())
    }

    private fun modNode(dryRun: Boolean, body: String = "") = """
        plugins { id("me.modmuss50.mod-publish-plugin") }
        publishMods {
            dryRun = $dryRun
            file = rootDir.resolve("CHANGELOG.md")
            version = "1.0.0"
            displayName = "Example"
            changelog = "Changes"
            type = STABLE
            modLoaders.add("fabric")
            $body
        }
    """.trimIndent()

    @Test
    fun `tagRelease tags after live uploads, also from the configuration cache`() = withRepository { url ->
        fixture.setUp(nodeScript = mavenNode(url))
        val output = fixture.runner("tagRelease", "publish", TOKEN).build().output
        assertTrue(output.indexOf("ToFixtureRepository") in 0 until output.indexOf(":tagRelease"), output)
        assertEquals(listOf("v1.0.0"), remoteTags())

        fixture.git("tag", "-d", "v1.0.0")
        fixture.remoteGit("tag", "-d", "v1.0.0")
        val cached = fixture.runner("tagRelease", "publish", TOKEN).build().output
        assertTrue(cached.contains("Reusing configuration cache"), cached)
        assertEquals(listOf("v1.0.0"), remoteTags())
    }

    @Test
    fun `tagRelease leaves no tag when an upload fails, also from the configuration cache`() {
        withRepository { url ->
            fixture.setUp(nodeScript = mavenNode(url))
            fixture.runner("tagRelease", "publish", TOKEN, "--continue").build()
            fixture.git("tag", "-d", "v1.0.0")
            fixture.remoteGit("tag", "-d", "v1.0.0")
        }
        val output = fixture.runner("tagRelease", "publish", TOKEN, "--continue").buildAndFail().output
        assertTrue(output.contains("Reusing configuration cache"), output)
        assertTrue(output.contains("[polyfrost:release.publish-failed]"), output)
        assertTrue(output.contains(":26.3-fabric:publishLibPublicationToFixtureRepository"), output)
        assertNull(localTag("v1.0.0"))
        assertEquals(emptyList<String>(), remoteTags())
    }

    @Test
    fun `tagRelease leaves no tag when a mod upload fails`() {
        fixture.setUp(nodeScript = modNode(dryRun = false, body = REFUSED_MODRINTH))
        val output = fixture.runner("tagRelease", "publishMods", TOKEN, "--continue").buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.publish-failed]"), output)
        assertTrue(output.contains(":26.3-fabric:publishModrinth"), output)
        assertNull(localTag("v1.0.0"))
    }

    @Test
    fun `an upload set up by hand without a token is skipped`() {
        val modrinth = REFUSED_MODRINTH.replace("accessToken = \"fake-token\"", "accessToken = providers.gradleProperty(\"unset\")")
        fixture.setUp(nodeScript = modNode(dryRun = false, body = modrinth))
        val output = fixture.runner("publishMods", TOKEN).build().output
        assertTrue(output.contains("warning: :26.3-fabric:publishModrinth: Modrinth is skipped because"), output)
        assertTrue(output.contains("Task :26.3-fabric:publishModrinth SKIPPED"), output)
    }

    @Test
    fun `tagRelease leaves no tag when an upload is skipped`() = withRepository { url ->
        fixture.setUp(nodeScript = mavenNode(url, "tasks.withType<PublishToMavenRepository>().configureEach { enabled = false }"))
        val output = fixture.runner("tagRelease", "publish", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.publish-failed]"), output)
        assertNull(localTag("v1.0.0"))
    }

    @Test
    fun `tagRelease is skipped when a node's upload is a dry run`() {
        fixture.setUp(nodeScript = modNode(dryRun = true, body = REFUSED_MODRINTH))
        val output = fixture.runner("tagRelease", "publishMods", TOKEN).build().output
        assertTrue(output.contains(":26.3-fabric:publishModrinth is a dry run"), output)
        assertNull(localTag("v1.0.0"))
    }

    @Test
    fun `a live upload in a node makes the preflight strict, also from the configuration cache`() = withRepository { url ->
        fixture.setUp(nodeScript = mavenNode(url))
        fixture.dir.resolve("README.md").writeText("Dirty\n")
        repeat(2) { run ->
            val output = fixture.runner("publish").buildAndFail().output
            assertTrue(output.contains("Release preflight for v1.0.0 failed"), output)
            assertTrue(output.contains("[polyfrost:release.dirty-tree]"), output)
            assertEquals(run == 1, output.contains("Reusing configuration cache"), output)
        }
    }

    @Test
    fun `no node uploads before every node's file is built`() {
        val modFile = """
            val modFile = tasks.register<Zip>("modFile") {
                from(rootDir.resolve("CHANGELOG.md"))
                archiveFileName = "example.jar"
                destinationDirectory = layout.buildDirectory
                // fails late, when an upload that doesn't wait has long started
                if (project.name == "26.3-fabric") {
                    doFirst {
                        Thread.sleep(5000)
                        throw GradleException("26.3 does not build")
                    }
                }
            }
        """.trimIndent()
        fixture.setUp(
            nodes = listOf("26.2-fabric", "26.3-fabric"),
            nodeScript = modNode(dryRun = false, body = REFUSED_MODRINTH)
                .replace("file = rootDir.resolve(\"CHANGELOG.md\")", "file = modFile.flatMap { it.archiveFile }")
                .replace("publishMods {", "$modFile\npublishMods {"),
        )
        val output = fixture.runner("publishMods", TOKEN).buildAndFail().output
        assertTrue(output.contains("26.3 does not build"), output)
        assertTrue(output.contains("Task :26.2-fabric:modFile"), output)
        assertFalse(output.contains("Task :26.2-fabric:publishModrinth"), output)
    }

    @Test
    fun `uploading one node builds only that node`() {
        fixture.setUp(nodes = listOf("26.2-fabric", "26.3-fabric"), nodeScript = modNode(dryRun = true, body = REFUSED_MODRINTH))
        val output = fixture.runner(":26.2-fabric:publishModrinth", TOKEN).build().output
        assertTrue(output.contains("Task :26.2-fabric:prepareRelease"), output)
        assertFalse(output.contains(":26.3-fabric:"), output)
    }

    @Test
    fun `preflight fails when unreleased entries would be left out of the notes`() {
        fixture.setUp(changelog = ReleaseFixture.CHANGELOG.replace("## [Unreleased]\n", "## [Unreleased]\n\n### Added\n\n- Forgotten\n"))
        val output = fixture.runner("releasePreflight", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.unreleased-entries]"), output)
        assertTrue(output.contains("patchChangelog"), output)
    }

    @Test
    fun `a mod that only builds for Ornithe needs no CurseForge project`() {
        fixture.setUp(toml = "publish.modrinth = \"abcdefgh\"\npublish.github = \"\"", nodes = listOf("1.8.9-ornithe"))
        val output = fixture.runner("releasePreflight", TOKEN).build().output
        assertTrue(output.contains("Release preflight for v1.0.0 passed"), output)
    }

    @Test
    fun `a Maven upload that stays in the dry-run folder is skipped and makes no tag`() {
        fixture.setUp(nodeScript = mavenNode("file://${fixture.dir}/build/polyfrost-maven-dry-run"))
        val output = fixture.runner("tagRelease", "publish", TOKEN).build().output
        assertTrue(output.contains("warning: [polyfrost:publish.missing-token] Maven is skipped"), output)
        assertTrue(output.contains("Skipping tag v1.0.0"), output)
        assertNull(localTag("v1.0.0"))
    }

    @Test
    fun `a node's GitHub upload joins the root's release`() {
        fixture.setUp(
            toml = "publish.modrinth = \"\"\npublish.curseforge = \"\"\npublish.github = \"Polyfrost/Example\"",
            nodeScript = modNode(dryRun = true).let { script ->
                "import org.polyfrost.gradle.BuildState\nimport org.polyfrost.gradle.features.publish.GithubRelease\n\n$script\n" +
                    "publishMods { github { GithubRelease.join(project, this, checkNotNull(BuildState.of(project).githubParent)) } }"
            },
        )
        val output = fixture.runner("publishGithub").build().output
        val root = output.indexOf("Task :publishGithub")
        assertTrue(root in 0 until output.indexOf("Task :26.3-fabric:publishGithub"), output)
        val upload = output.substringAfter("Task :26.3-fabric:publishGithub")
        assertTrue(upload.contains("Display name: Example 1.0.0"), output)
        assertTrue(upload.contains("- Fixed the sprint toggle"), output)
    }
}
