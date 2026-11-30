package org.polyfrost.gradle.publish

import java.io.File
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.publish.ChangelogSections

class ChangelogSectionsTest {
    @TempDir
    lateinit var dir: File

    private val changelog = """
        # Changelog

        ## [Unreleased]

        ### Added

        - Not released yet

        ## [1.3.5] - 2026-11-17

        ### Changed

        - Updated to OneConfig 1.8.0

        ### Fixed

        - Fixed sprinting in water

        ## [1.3.4] - 2026-11-13

        ### Removed

        - Removed the HUD text reset button

        ## [1.3.3] - 2026-10-23

        [Unreleased]: https://github.com/Polyfrost/PolySprint/compare/v1.3.5...HEAD
        [1.3.5]: https://github.com/Polyfrost/PolySprint/compare/v1.3.4...v1.3.5
        [1.3.4]: https://github.com/Polyfrost/PolySprint/compare/v1.3.3...v1.3.4
    """.trimIndent()

    private fun project(text: String, version: String = "1.3.5"): Project {
        dir.resolve("CHANGELOG.md").writeText(text)
        val project = ProjectBuilder.builder().withProjectDir(dir).build()
        ChangelogSections.install(project, project.provider { version })
        return project
    }

    @Test
    fun `renders only the requested section without its heading`() {
        val text = ChangelogSections.render(project(changelog), "1.3.5")
        assertEquals(
            "### Changed\n\n- Updated to OneConfig 1.8.0\n\n### Fixed\n\n- Fixed sprinting in water",
            text,
        )
    }

    @Test
    fun `leaves out link references`() {
        val text = ChangelogSections.render(project(changelog), "1.3.4")!!
        assertFalse(text.contains("https://"), text)
        assertFalse(text.contains("[1.3.4]:"), text)
        assertEquals("### Removed\n\n- Removed the HUD text reset button", text)
    }

    @Test
    fun `crlf files render with plain newlines`() {
        val text = ChangelogSections.render(project(changelog.replace("\n", "\r\n")), "1.3.4")
        assertEquals("### Removed\n\n- Removed the HUD text reset button", text)
    }

    @Test
    fun `a missing section renders as null`() {
        assertNull(ChangelogSections.render(project(changelog), "9.9.9"))
    }

    @Test
    fun `an empty section renders as null`() {
        assertNull(ChangelogSections.render(project(changelog), "1.3.3"))
    }

    @Test
    fun `a missing changelog file renders as null`() {
        val project = ProjectBuilder.builder().withProjectDir(dir).build()
        ChangelogSections.install(project, project.provider { "1.0.0" })
        assertNull(ChangelogSections.render(project, "1.0.0"))
    }

    @Test
    fun `legacy non-semver headings still parse`() {
        val text = """
            # Changelog

            ## [Unreleased]

            ## [2.0.1] - 2021-06-01

            ### Fixed

            - Thing

            ## [2.0.0.73-pre.12] - 2021-05-01

            ### Added

            - Pre-release work
        """.trimIndent()
        val project = project(text, "2.0.1")
        assertEquals("### Added\n\n- Pre-release work", ChangelogSections.render(project, "2.0.0.73-pre.12"))
        assertEquals("### Fixed\n\n- Thing", ChangelogSections.render(project, "2.0.1"))
    }

    @Test
    fun `patchChangelog is available`() {
        val project = project(changelog)
        assertTrue(project.tasks.names.contains("patchChangelog"))
    }
}
