package org.polyfrost.gradle.features.publish

import java.io.File
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.changelog.Changelog
import org.jetbrains.changelog.ChangelogPlugin
import org.jetbrains.changelog.ChangelogPluginExtension
import org.jetbrains.changelog.ChangelogSectionUrlBuilder

object ChangelogSections {
    const val HEADER_VERSION = """\d+(?:\.\d+)*(?:-[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?(?:\+[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?"""

    private val LINE_BREAK = Regex("\\R")

    fun install(project: Project, version: Provider<String>) {
        project.pluginManager.apply(ChangelogPlugin::class.java)
        project.extensions.getByType(ChangelogPluginExtension::class.java).apply {
            path.set(project.layout.projectDirectory.file(KeepAChangelog.FILE).asFile.absolutePath)
            this.version.set(version)
            groups.set(KeepAChangelog.CATEGORIES)
            headerParserRegex.set(HEADER_VERSION)
            keepUnreleasedSection.set(true)
            combinePreReleases.set(false)
            lineSeparator.set("\n")
        }
    }

    // the changelog plugin is on the root project, which the other projects can't read, so this parses the file itself
    fun render(rootDir: File, version: String): String? {
        val file = rootDir.resolve(KeepAChangelog.FILE)
        if (!file.isFile) return null
        val changelog = Changelog(
            content = file.readText(Charsets.UTF_8).replace(LINE_BREAK, "\n"),
            defaultPreTitle = null,
            defaultTitle = null,
            defaultIntroduction = null,
            unreleasedTerm = KeepAChangelog.UNRELEASED,
            groups = KeepAChangelog.CATEGORIES,
            headerParserRegex = Regex(HEADER_VERSION),
            itemPrefix = "-",
            repositoryUrl = null,
            sectionUrlBuilder = ChangelogSectionUrlBuilder { url, _, _, _ -> url },
            lineSeparator = "\n",
            headerInlineLink = false,
        )
        val item = changelog.items[version] ?: return null
        val section = item.withHeader(false).withLinkedHeader(false).withLinks(false).withSummary(true).withEmptySections(false)
        return changelog.renderItem(section, Changelog.OutputType.MARKDOWN)
            .trim()
            .ifBlank { null }
    }

    fun raw(rootDir: File, version: String): String? {
        val file = rootDir.resolve(KeepAChangelog.FILE)
        if (!file.isFile) return null
        val heading = Regex("^##\\s+\\[?v?" + Regex.escape(version) + "]?(\\s.*)?$")
        val lines = file.readLines(Charsets.UTF_8)
        val scanned = KeepAChangelog.scan(lines)
        val start = scanned.indexOfFirst { (_, line, inFence) -> !inFence && heading.matches(line.trimEnd()) }
        if (start < 0) return null
        val end = (start + 1 until lines.size).firstOrNull { !scanned[it].third && lines[it].startsWith("## ") } ?: lines.size
        return lines.subList(start + 1, end).joinToString("\n").trim().ifEmpty { null }
    }
}
