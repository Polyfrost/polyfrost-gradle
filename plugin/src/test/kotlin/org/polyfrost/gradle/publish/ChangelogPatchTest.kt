package org.polyfrost.gradle.publish

import java.time.LocalDate
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.polyfrost.gradle.features.publish.ChangelogFinding
import org.polyfrost.gradle.features.publish.ChangelogLint
import org.polyfrost.gradle.features.publish.ChangelogPatch

class ChangelogPatchTest {
    private val date = LocalDate.of(2026, 11, 29)

    private val before = """
        # Changelog

        Intro text stays, based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

        ## [Unreleased]

        ### Added

        - A toggle

        ## [1.0.0] - 2026-11-20

        ### Fixed

        - Fixed the sprint toggle
    """.trimIndent() + "\n"

    @Test
    fun `moves the Unreleased entries into a dated section and keeps everything else`() {
        val expected = """
            # Changelog

            Intro text stays, based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

            ## [Unreleased]

            ## [1.1.0] - 2026-11-29

            ### Added

            - A toggle

            ## [1.0.0] - 2026-11-20

            ### Fixed

            - Fixed the sprint toggle
        """.trimIndent() + "\n"
        val after = ChangelogPatch.patch(before, "1.1.0", date)
        assertEquals(expected, after)
        assertEquals(emptyList<ChangelogFinding>(), ChangelogLint.lint(after))
    }

    @Test
    fun `keeps crlf line endings`() {
        val after = ChangelogPatch.patch(before.replace("\n", "\r\n"), "1.1.0", date)
        assertTrue(after.contains("## [Unreleased]\r\n\r\n## [1.1.0] - 2026-11-29\r\n\r\n### Added"), after)
        assertEquals(after.count { it == '\n' }, after.split("\r\n").size - 1)
    }

    @Test
    fun `works when Unreleased is the last section`() {
        val text = "# Changelog\n\n## [Unreleased]\n\n### Added\n\n- First\n"
        assertEquals(
            "# Changelog\n\n## [Unreleased]\n\n## [0.1.0] - 2026-11-29\n\n### Added\n\n- First\n",
            ChangelogPatch.patch(text, "0.1.0", date),
        )
    }

    @Test
    fun `an empty Unreleased section is refused`() {
        val text = before.replace("### Added\n\n- A toggle\n\n", "")
        val error = assertThrows<GradleException> { ChangelogPatch.patch(text, "1.1.0", date) }
        assertTrue(error.message!!.contains("[Unreleased]"), error.message)
    }

    @Test
    fun `an existing section for the version is refused`() {
        val error = assertThrows<GradleException> { ChangelogPatch.patch(before, "1.0.0", date) }
        assertTrue(error.message!!.contains("1.0.0"), error.message)
    }

    @Test
    fun `a missing Unreleased section is refused`() {
        val text = before.replace("## [Unreleased]\n\n### Added\n\n- A toggle\n\n", "")
        assertThrows<GradleException> { ChangelogPatch.patch(text, "1.1.0", date) }
    }
}
