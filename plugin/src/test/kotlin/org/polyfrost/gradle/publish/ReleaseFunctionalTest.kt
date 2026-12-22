package org.polyfrost.gradle.publish

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.publish.ReleaseFixture.Companion.TOKEN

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

    // answers every upload with the status and every download with 404
    private fun <T> withRepository(status: Int = 201, action: (String) -> T): T {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            exchange.requestBody.readAllBytes()
            exchange.sendResponseHeaders(if (exchange.requestMethod == "PUT") status else 404, -1)
            exchange.close()
        }
        server.start()
        try {
            return action("http://127.0.0.1:${server.address.port}/")
        } finally {
            server.stop(0)
        }
    }

    private fun mavenNode(url: String, extra: String = "") = """
        plugins { `maven-publish` }
        publishing {
            publications.create<MavenPublication>("lib") {
                groupId = "org.polyfrost"
                artifactId = "example"
                version = "1.0.0"
                artifact(rootDir.resolve("CHANGELOG.md")) { extension = "md" }
            }
            repositories.maven("$url") {
                name = "fixture"
                isAllowInsecureProtocol = true
            }
        }
        $extra
    """.trimIndent()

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

    // port 1 on the loopback address refuses every connection
    private val refusedModrinth = """
        maxRetries = 1
        modrinth {
            apiEndpoint = "http://127.0.0.1:1"
            accessToken = "fake-token"
            projectId = "abcdefgh"
            minecraftVersions.add("26.3")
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
        fixture.setUp(nodeScript = modNode(dryRun = false, body = refusedModrinth))
        val output = fixture.runner("tagRelease", "publishMods", TOKEN, "--continue").buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.publish-failed]"), output)
        assertTrue(output.contains(":26.3-fabric:publishModrinth"), output)
        assertNull(localTag("v1.0.0"))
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
        fixture.setUp(nodeScript = modNode(dryRun = true, body = refusedModrinth))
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
    fun `the preflight refuses a live release whose Maven upload stays in the dry-run folder`() {
        fixture.setUp(nodeScript = mavenNode("file://${fixture.dir}/build/polyfrost-maven-dry-run"))
        val output = fixture.runner("tagRelease", "publish", TOKEN).buildAndFail().output
        assertTrue(output.contains("[polyfrost:release.maven-local]"), output)
        assertTrue(output.contains(":26.3-fabric:publishLibPublicationToFixtureRepository"), output)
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
