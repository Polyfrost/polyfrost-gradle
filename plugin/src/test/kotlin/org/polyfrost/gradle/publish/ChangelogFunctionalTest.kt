package org.polyfrost.gradle.publish

import java.io.File
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.publish.ChangelogFinding
import org.polyfrost.gradle.features.publish.ChangelogLint

class ChangelogFunctionalTest {
    @TempDir
    lateinit var root: File

    private lateinit var fixture: ReleaseFixture

    @BeforeEach
    fun setUp() {
        fixture = ReleaseFixture(root)
    }

    private fun changelog(): File = fixture.dir.resolve("CHANGELOG.md")

    @Test
    fun `changelogLint passes on a valid changelog`() {
        fixture.setUp()
        fixture.runner("changelogLint").build()
    }

    @Test
    fun `changelogLint reports path, line, rule and fix`() {
        fixture.setUp(changelog = ReleaseFixture.CHANGELOG.replace("### Fixed", "### Bugfixes"))
        val output = fixture.runner("changelogLint").buildAndFail().output
        assertTrue(output.contains("CHANGELOG.md:9: [polyfrost:changelog.category]"), output)
        assertTrue(output.contains("->"), output)
    }

    @Test
    fun `changelogLint is part of the source checks`() {
        fixture.setUp()
        val output = fixture.runner("polyCheckSource", "-m").build().output
        assertTrue(output.contains(":changelogLint SKIPPED"), output)
        assertTrue(output.contains(":changelogRequireEntry SKIPPED"), output)
    }

    @Test
    fun `changelogLint notices a new tag although the changelog is unchanged`() {
        fixture.setUp()
        val full = fixture.git("rev-parse", "HEAD")
        changelog().writeText(ReleaseFixture.CHANGELOG.substringBefore("## [0.9.0]"))
        fixture.commitAll("Drop old section")
        fixture.runner("changelogLint").build()
        fixture.git("tag", "-a", "v1.0.0", "-m", "1.0.0", full)
        val output = fixture.runner("changelogLint").buildAndFail().output
        assertTrue(output.contains("[polyfrost:changelog.removed-section]"), output)
    }

    @Test
    fun `changelogLint reports a section removed since the last tag`() {
        fixture.setUp()
        fixture.git("tag", "-a", "v1.0.0", "-m", "1.0.0")
        changelog().writeText(ReleaseFixture.CHANGELOG.substringBefore("## [0.9.0]"))
        fixture.commitAll("Drop old section")
        val output = fixture.runner("changelogLint").buildAndFail().output
        assertTrue(output.contains("[polyfrost:changelog.removed-section]"), output)
        assertTrue(output.contains("0.9.0"), output)
        assertTrue(output.contains("v1.0.0"), output)
    }

    @Test
    fun `validateChangelog fails without a section for the version`() {
        fixture.setUp(version = "1.1.0")
        val output = fixture.runner("validateChangelog").buildAndFail().output
        assertTrue(output.contains("## [1.1.0] - "), output)
    }

    @Test
    fun `validateChangelog passes with a dated section`() {
        fixture.setUp()
        fixture.runner("validateChangelog").build()
    }

    private fun changeSourceOnBranch(touchUnreleased: Boolean) {
        fixture.git("checkout", "-q", "-b", "feature")
        fixture.dir.resolve("src/main/java/example/Example.java")
            .writeText("package example;\n\npublic class Example {\n    int x;\n}\n")
        if (touchUnreleased) {
            changelog().writeText(
                ReleaseFixture.CHANGELOG.replace("## [Unreleased]\n", "## [Unreleased]\n\n### Added\n\n- A field\n"),
            )
        }
        fixture.commitAll("Change source")
    }

    @Test
    fun `changelogRequireEntry fails when src changed but Unreleased did not`() {
        fixture.setUp()
        changeSourceOnBranch(touchUnreleased = false)
        val output = fixture.runner("changelogRequireEntry", "-Ppolyfrost.baseRef=origin/main").buildAndFail().output
        assertTrue(output.contains("[polyfrost:changelog.require-entry]"), output)
        assertTrue(output.contains("Changelog skipped: <reason>"), output)
    }

    @Test
    fun `changelogRequireEntry reads GITHUB_BASE_REF`() {
        fixture.setUp()
        changeSourceOnBranch(touchUnreleased = false)
        val output = fixture.runner("changelogRequireEntry")
            .withEnvironment(fixture.env + ("GITHUB_BASE_REF" to "main"))
            .buildAndFail().output
        assertTrue(output.contains("[polyfrost:changelog.require-entry]"), output)
    }

    @Test
    fun `changelogRequireEntry passes when Unreleased changed`() {
        fixture.setUp()
        changeSourceOnBranch(touchUnreleased = true)
        fixture.runner("changelogRequireEntry", "-Ppolyfrost.baseRef=origin/main").build()
    }

    @Test
    fun `changelogRequireEntry passes when only non-source files changed`() {
        fixture.setUp()
        fixture.git("checkout", "-q", "-b", "docs")
        fixture.dir.resolve("README.md").writeText("Docs\n")
        fixture.commitAll("Docs")
        fixture.runner("changelogRequireEntry", "-Ppolyfrost.baseRef=origin/main").build()
    }

    @Test
    fun `changelogRequireEntry is skipped with the skip flag`() {
        fixture.setUp()
        changeSourceOnBranch(touchUnreleased = false)
        val output = fixture.runner(
            "changelogRequireEntry",
            "-Ppolyfrost.baseRef=origin/main",
            "-Ppolyfrost.skipChangelog",
        ).build().output
        assertFalse(output.contains("[polyfrost:changelog.require-entry]"), output)
    }

    @Test
    fun `changelogRequireEntry is skipped with a reason in the pull request description`() {
        fixture.setUp()
        changeSourceOnBranch(touchUnreleased = false)
        val output = fixture.runner("changelogRequireEntry")
            .withEnvironment(
                fixture.env + mapOf("GITHUB_BASE_REF" to "main", "PULL_REQUEST_DESCRIPTION" to "Moves a field.\r\n\r\nChangelog skipped: only moves code\r\n"),
            )
            .build().output
        assertTrue(output.contains("only moves code"), output)
    }

    @Test
    fun `changelogRequireEntry does nothing without a base ref`() {
        fixture.setUp()
        changeSourceOnBranch(touchUnreleased = false)
        fixture.runner("changelogRequireEntry").build()
    }

    @Test
    fun `patchChangelog is exposed on the root`() {
        fixture.setUp()
        val output = fixture.runner("tasks", "--all").build().output
        assertTrue(output.contains("patchChangelog"), output)
    }

    @Test
    fun `patchChangelog turns Unreleased into a dated section that passes the lint`() {
        fixture.setUp(
            version = "1.1.0",
            changelog = ReleaseFixture.CHANGELOG.replace("## [Unreleased]\n", "## [Unreleased]\n\n### Added\n\n- A toggle\n"),
        )
        fixture.runner("patchChangelog").build()
        val text = changelog().readText()
        val today = LocalDate.now().toString()
        assertTrue(text.contains("## [Unreleased]"), text)
        assertTrue(text.contains("## [1.1.0] - $today\n\n### Added\n\n- A toggle"), text)
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(text))
        fixture.runner("validateChangelog").build()
    }
}
