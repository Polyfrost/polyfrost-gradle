package org.polyfrost.gradle.features.publish

import java.time.LocalDate
import java.time.format.DateTimeParseException

class ChangelogSection(
    val line: Int,
    val heading: String,
    val label: String?,
    val dateText: String?,
    val wellFormed: Boolean,
    val unreleased: Boolean,
    val body: List<IndexedValue<String>>,
) {
    val version: LenientVersion? get() = label?.let(LenientVersion::parse)

    val date: LocalDate? get() = dateText?.let {
        try {
            LocalDate.parse(it)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    val categories: List<IndexedValue<String>>
        get() = body.mapNotNull { (line, text) -> CATEGORY.matchEntire(text)?.let { IndexedValue(line, it.groupValues[1].trim()) } }

    val isEmpty: Boolean
        get() = body.none { (_, text) -> text.isNotBlank() && !CATEGORY.matches(text) }

    companion object {
        val CATEGORY = Regex("""###\s+(.*?)\s*""")
    }
}

class ParsedChangelog(val lines: List<String>, val sections: List<ChangelogSection>) {
    val firstContentLine: IndexedValue<String>?
        get() = lines.withIndex().firstOrNull { it.value.isNotBlank() }?.let { IndexedValue(it.index + 1, it.value) }

    fun section(version: String): ChangelogSection? = sections.firstOrNull { !it.unreleased && it.label == version }
}

object KeepAChangelog {
    const val FILE = "CHANGELOG.md"
    const val TITLE = "# Changelog"
    const val UNRELEASED = "Unreleased"
    const val FORMAT_URL = "https://keepachangelog.com/"
    const val PRELUDE = "All notable changes to this project are documented in this file.\n\n" +
        "The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),\n" +
        "and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html)."

    val CATEGORIES = listOf("Added", "Changed", "Deprecated", "Removed", "Fixed", "Security")

    private val RELEASE = Regex("""\[([^\]]+)] - (\d{4}-\d{2}-\d{2})(?: \[YANKED])?""")
    private val BRACKETED = Regex("""\[([^\]]+)].*""")
    private val LINK_REFERENCE = Regex("""\[[^\]]+]:\s*\S.*""")
    private val LEGACY_VERSION = Regex("""^\[?[vV]?([0-9][0-9A-Za-z.+-]*?)(?:]|\s|$|:|\)).*""")

    fun lines(text: String): List<String> = text.lines()

    fun parse(text: String): ParsedChangelog {
        val lines = lines(text)
        val sections = mutableListOf<ChangelogSection>()
        var current: Triple<Int, String, MutableList<IndexedValue<String>>>? = null

        fun close() {
            val (line, heading, body) = current ?: return
            sections += section(line, heading, body)
        }

        for ((index, raw, inFence) in scan(lines)) {
            val text = raw.trimEnd()
            if (!inFence && text.startsWith("## ")) {
                close()
                current = Triple(index + 1, text.removePrefix("## ").trim(), mutableListOf())
                continue
            }
            if (!inFence && LINK_REFERENCE.matches(text)) continue
            val body = current?.third ?: continue
            body += IndexedValue(index + 1, if (inFence) "" else text)
        }
        close()
        return ParsedChangelog(lines, sections)
    }

    fun headingVersions(text: String): Set<String> = scan(lines(text))
        .filter { !it.third && it.second.startsWith("## ") }
        .mapNotNull { (_, raw, _) ->
            val heading = raw.removePrefix("## ").trim()
            if (heading.equals("[$UNRELEASED]", ignoreCase = true) || heading.equals(UNRELEASED, ignoreCase = true)) return@mapNotNull null
            LEGACY_VERSION.matchEntire(heading)?.groupValues?.get(1)?.trimEnd('.', '-')?.takeIf { LenientVersion.parse(it) != null }
        }
        .toSet()

    private fun section(line: Int, heading: String, body: List<IndexedValue<String>>): ChangelogSection {
        if (heading == "[$UNRELEASED]") return ChangelogSection(line, heading, null, null, true, true, body)
        RELEASE.matchEntire(heading)?.let {
            return ChangelogSection(line, heading, it.groupValues[1], it.groupValues[2], true, false, body)
        }
        val label = BRACKETED.matchEntire(heading)?.groupValues?.get(1)
            ?: LEGACY_VERSION.matchEntire(heading)?.groupValues?.get(1)
        val unreleased = label.equals(UNRELEASED, ignoreCase = true) || heading.equals(UNRELEASED, ignoreCase = true)
        return ChangelogSection(line, heading, if (unreleased) null else label, null, false, unreleased, body)
    }

    internal fun scan(lines: List<String>): List<Triple<Int, String, Boolean>> {
        var fence = false
        return lines.mapIndexed { index, line ->
            val trimmed = line.trimStart()
            val toggles = trimmed.startsWith("```") || trimmed.startsWith("~~~")
            val inFence = fence || toggles
            if (toggles) fence = !fence
            Triple(index, line, inFence)
        }
    }
}
