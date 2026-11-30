package org.polyfrost.gradle.features.publish

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.changelog.Changelog
import org.jetbrains.changelog.ChangelogPlugin
import org.jetbrains.changelog.ChangelogPluginExtension

object ChangelogSections {
    const val HEADER_VERSION = """\d+(?:\.\d+)*(?:-[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?(?:\+[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?"""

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

    fun render(project: Project, version: String): String? {
        val ext = project.extensions.findByType(ChangelogPluginExtension::class.java) ?: return null
        if (!project.file(ext.path.get()).isFile) return null
        val item = ext.getOrNull(version) ?: return null
        val section = item.withHeader(false).withLinkedHeader(false).withLinks(false).withSummary(true).withEmptySections(false)
        return ext.renderItem(section, Changelog.OutputType.MARKDOWN)
            .replace("\r\n", "\n")
            .trim()
            .ifBlank { null }
    }
}
