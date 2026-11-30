package org.polyfrost.gradle.features.publish

import java.time.LocalDate
import org.gradle.api.GradleException

object ChangelogPatch {
    fun patch(text: String, version: String, date: LocalDate): String {
        val separator = if (text.contains("\r\n")) "\r\n" else "\n"
        val parsed = KeepAChangelog.parse(text)
        val unreleased = parsed.sections.firstOrNull { it.unreleased }
            ?: throw GradleException(
                "${KeepAChangelog.FILE} has no ## [${KeepAChangelog.UNRELEASED}] section to release. " +
                    "Add one with the changes for $version, then run patchChangelog again.",
            )
        if (parsed.section(version) != null) {
            throw GradleException(
                "${KeepAChangelog.FILE} already has a ## [$version] section. " +
                    "Bump mod.version, or add the entries to that section by hand.",
            )
        }
        if (unreleased.isEmpty) {
            throw GradleException(
                "The ## [${KeepAChangelog.UNRELEASED}] section is empty, so there is nothing to release as $version. " +
                    "Add the changes under ### Added, ### Fixed or another category first.",
            )
        }

        val lines = parsed.lines
        val next = parsed.sections.firstOrNull { it.line > unreleased.line }?.line?.minus(1) ?: lines.size
        val body = lines.subList(unreleased.line, next).dropWhile(String::isBlank).dropLastWhile(String::isBlank)
        val result = buildList {
            addAll(lines.subList(0, unreleased.line))
            add("")
            add("## [$version] - $date")
            add("")
            addAll(body)
            if (next < lines.size) {
                add("")
                addAll(lines.subList(next, lines.size))
            } else {
                add("")
            }
        }
        return result.joinToString(separator) { it.removeSuffix("\r") }
    }
}
