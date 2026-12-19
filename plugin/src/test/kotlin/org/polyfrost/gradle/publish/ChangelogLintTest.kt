package org.polyfrost.gradle.publish

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.publish.ChangelogFinding
import org.polyfrost.gradle.features.publish.ChangelogLint

class ChangelogLintTest {
    private val valid = """
        # Changelog

        The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

        ## [Unreleased]

        ### Added

        - Something new

        ## [1.10.0] - 2026-11-17

        ### Changed

        - Updated to OneConfig 1.8.0

        ## [1.9.0] - 2026-10-01

        ### Fixed

        - A crash

        ### Security

        - A hole
    """.trimIndent()

    private fun rules(findings: List<ChangelogFinding>) = findings.map { it.rule }

    private fun only(rule: String, findings: List<ChangelogFinding>): ChangelogFinding {
        assertEquals(listOf(rule), rules(findings), findings.joinToString("\n"))
        return findings.single()
    }

    @Test
    fun `a valid changelog without link references has no findings`() {
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(valid))
    }

    @Test
    fun `crlf line endings are accepted`() {
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(valid.replace("\n", "\r\n")))
    }

    @Test
    fun `link references are allowed but not required`() {
        val withLinks = "$valid\n\n[Unreleased]: https://example.com/compare\n[1.10.0]: https://example.com/1.10.0\n"
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(withLinks))
    }

    @Test
    fun `a missing title is reported on line 1`() {
        val finding = only("changelog.title", ChangelogLint.lint(valid.replace("# Changelog", "# Changes")))
        assertEquals(1, finding.line)
        assertEquals(Severity.ERROR, finding.severity)
        assertTrue(finding.fix.contains("# Changelog"), finding.fix)
    }

    @Test
    fun `a missing unreleased section is reported`() {
        val text = valid.replace("## [Unreleased]\n\n### Added\n\n- Something new\n\n", "")
        val finding = only("changelog.unreleased", ChangelogLint.lint(text))
        assertTrue(finding.fix.contains("## [Unreleased]"), finding.fix)
    }

    @Test
    fun `an unreleased section below a release is reported`() {
        val text = """
            # Changelog

            Based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

            ## [1.0.0] - 2026-01-01

            ### Added

            - First

            ## [Unreleased]
        """.trimIndent()
        val finding = only("changelog.unreleased", ChangelogLint.lint(text))
        assertEquals(11, finding.line)
    }

    @Test
    fun `an undated heading is reported with its line`() {
        val finding = only("changelog.heading", ChangelogLint.lint(valid.replace("## [1.9.0] - 2026-10-01", "## [1.9.0]")))
        assertEquals(17, finding.line)
        assertTrue(finding.fix.contains("## [1.9.0] - YYYY-MM-DD"), finding.fix)
    }

    @Test
    fun `an old style heading is reported`() {
        only("changelog.heading", ChangelogLint.lint(valid.replace("## [1.9.0] - 2026-10-01", "## 1.9.0")))
    }

    @Test
    fun `an impossible date is reported`() {
        only("changelog.heading", ChangelogLint.lint(valid.replace("2026-10-01", "2026-13-40")))
    }

    @Test
    fun `a yanked release heading is accepted`() {
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(valid.replace("2026-10-01", "2026-10-01 [YANKED]")))
    }

    @Test
    fun `versions out of descending order are reported`() {
        val text = valid.replace("[1.10.0]", "[1.8.0]")
        val finding = only("changelog.order", ChangelogLint.lint(text))
        assertEquals(17, finding.line)
    }

    @Test
    fun `a duplicated version is reported`() {
        val text = valid.replace("[1.9.0]", "[1.10.0]")
        val finding = only("changelog.duplicate", ChangelogLint.lint(text))
        assertEquals(17, finding.line)
    }

    @Test
    fun `a changelog without the Keep a Changelog prelude is reported on the title`() {
        val text = valid.replace("The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).\n\n", "")
        val finding = only("changelog.prelude", ChangelogLint.lint(text))
        assertEquals(1, finding.line)
        assertTrue(finding.fix.contains("https://keepachangelog.com/en/1.1.0/"), finding.fix)
    }

    @Test
    fun `entries outside a category are reported once per section`() {
        val text = valid.replace("### Changed\n\n", "").replace("- Updated to OneConfig 1.8.0", "- Updated to OneConfig 1.8.0\n- Another")
        val finding = only("changelog.uncategorized", ChangelogLint.lint(text))
        assertEquals(13, finding.line)
    }

    @Test
    fun `an unknown category is reported`() {
        val finding = only("changelog.category", ChangelogLint.lint(valid.replace("### Fixed", "### Bug fixes")))
        assertTrue(finding.message.contains("Bug fixes"), finding.message)
        assertTrue(finding.fix.contains("Fixed"), finding.fix)
    }

    @Test
    fun `a legacy non-semver version is a warning and still ordered leniently`() {
        val text = """
            # Changelog

            Based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

            ## [Unreleased]

            ## [2.0.1] - 2021-06-01

            ### Fixed

            - Thing

            ## [2.0.0.73-pre.12] - 2021-05-01

            ### Added

            - Pre

            ## [2.0.0] - 2021-04-01

            ### Added

            - Older
        """.trimIndent()
        val finding = only("changelog.non-semver", ChangelogLint.lint(text))
        assertEquals(Severity.WARNING, finding.severity)
        assertEquals(13, finding.line)
    }

    @Test
    fun `a legacy pre-release above its release is out of order`() {
        val text = """
            # Changelog

            Based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

            ## [Unreleased]

            ## [2.0.0.73-pre.12] - 2021-05-01

            ## [2.0.0.73] - 2021-04-01
        """.trimIndent()
        assertEquals(
            listOf("changelog.non-semver", "changelog.non-semver", "changelog.order"),
            rules(ChangelogLint.lint(text)).sorted(),
        )
    }

    @Test
    fun `headings inside code fences are ignored`() {
        val text = valid.replace("- A hole", "- A hole\n\n```\n## not a heading\n### Nope\n```")
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(text))
    }

    @Test
    fun `a section that was in the last tag but is gone now is reported`() {
        val previous = valid
        val current = valid.replace(Regex("## \\[1\\.9\\.0][\\s\\S]*"), "")
        val finding = only("changelog.removed-section", ChangelogLint.lint(current, previous, "v1.10.0"))
        assertTrue(finding.message.contains("1.9.0"), finding.message)
        assertTrue(finding.message.contains("v1.10.0"), finding.message)
    }

    @Test
    fun `sections from an old style changelog at the last tag must still exist`() {
        val previous = "## 1.10.0\n- Updated\n\n## 1.9.0\n- Fixed\n\n## 1.8.0\n- Old\n"
        val finding = only("changelog.removed-section", ChangelogLint.lint(valid, previous, "v1.10.0"))
        assertTrue(finding.message.contains("1.8.0"), finding.message)
    }

    @Test
    fun `no previous changelog skips the removed section check`() {
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(valid, null, null))
    }
}
