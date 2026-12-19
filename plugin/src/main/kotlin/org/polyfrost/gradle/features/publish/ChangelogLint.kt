package org.polyfrost.gradle.features.publish

import org.polyfrost.gradle.Severity

data class ChangelogFinding(
    val line: Int,
    val rule: String,
    val severity: Severity,
    val message: String,
    val fix: String,
) {
    fun format(path: String): String = "$path:$line: [polyfrost:$rule] $message -> $fix"
}

object ChangelogLint {
    const val TITLE = "changelog.title"
    const val UNRELEASED = "changelog.unreleased"
    const val HEADING = "changelog.heading"
    const val NON_SEMVER = "changelog.non-semver"
    const val ORDER = "changelog.order"
    const val DUPLICATE = "changelog.duplicate"
    const val CATEGORY = "changelog.category"
    const val REMOVED = "changelog.removed-section"
    const val PRELUDE = "changelog.prelude"
    const val UNCATEGORIZED = "changelog.uncategorized"

    private val LIST_ITEM = Regex("""\s{0,3}[-*+]\s+\S.*""")

    fun lint(text: String, previous: String? = null, previousTag: String? = null): List<ChangelogFinding> {
        val parsed = KeepAChangelog.parse(text)
        val findings = mutableListOf<ChangelogFinding>()
        checkTitle(parsed, findings)
        checkPrelude(parsed, findings)
        checkUnreleased(parsed, findings)
        checkReleases(parsed, findings)
        checkCategories(parsed, findings)
        checkUncategorized(parsed, findings)
        if (previous != null) checkRemoved(parsed, text, previous, previousTag ?: "the last tag", findings)
        return findings.sortedBy { it.line }
    }

    private fun checkTitle(parsed: ParsedChangelog, findings: MutableList<ChangelogFinding>) {
        val first = parsed.firstContentLine
        if (first?.value?.trimEnd() == KeepAChangelog.TITLE) return
        findings += ChangelogFinding(
            first?.index ?: 1,
            TITLE,
            Severity.ERROR,
            "The changelog must start with the title \"${KeepAChangelog.TITLE}\".",
            "Make \"${KeepAChangelog.TITLE}\" the first line of CHANGELOG.md.",
        )
    }

    private fun checkPrelude(parsed: ParsedChangelog, findings: MutableList<ChangelogFinding>) {
        val title = parsed.firstContentLine?.takeIf { it.value.trimEnd() == KeepAChangelog.TITLE } ?: return
        val end = parsed.sections.firstOrNull()?.line ?: (parsed.lines.size + 1)
        val prelude = parsed.lines.subList(title.index, end - 1)
        if (prelude.any { KeepAChangelog.FORMAT_URL in it }) return
        findings += ChangelogFinding(
            title.index,
            PRELUDE,
            Severity.ERROR,
            "The changelog has no Keep a Changelog prelude between the title and the first section.",
            "Add the prelude under the title: \"${KeepAChangelog.PRELUDE.replace("\n", " ")}\"",
        )
    }

    private fun checkUnreleased(parsed: ParsedChangelog, findings: MutableList<ChangelogFinding>) {
        val unreleased = parsed.sections.filter { it.unreleased }
        if (unreleased.isEmpty()) {
            findings += ChangelogFinding(
                parsed.sections.firstOrNull()?.line ?: 1,
                UNRELEASED,
                Severity.ERROR,
                "The changelog has no ## [${KeepAChangelog.UNRELEASED}] section.",
                "Add \"## [${KeepAChangelog.UNRELEASED}]\" above the newest release; new entries go there until the next release.",
            )
            return
        }
        unreleased.forEach { section ->
            if (!section.wellFormed) {
                findings += ChangelogFinding(
                    section.line,
                    UNRELEASED,
                    Severity.ERROR,
                    "\"## ${section.heading}\" is not a Keep a Changelog unreleased heading.",
                    "Write it as \"## [${KeepAChangelog.UNRELEASED}]\".",
                )
            }
        }
        val first = unreleased.first()
        if (parsed.sections.first() !== first) {
            findings += ChangelogFinding(
                first.line,
                UNRELEASED,
                Severity.ERROR,
                "## [${KeepAChangelog.UNRELEASED}] must come before every release section.",
                "Move the ## [${KeepAChangelog.UNRELEASED}] section to the top, right under the title.",
            )
        }
        unreleased.drop(1).forEach {
            findings += ChangelogFinding(
                it.line,
                DUPLICATE,
                Severity.ERROR,
                "The changelog has more than one ## [${KeepAChangelog.UNRELEASED}] section.",
                "Merge the entries into the first ## [${KeepAChangelog.UNRELEASED}] section and delete this one.",
            )
        }
    }

    private fun checkReleases(parsed: ParsedChangelog, findings: MutableList<ChangelogFinding>) {
        val seen = mutableMapOf<String, Int>()
        var previous: LenientVersion? = null
        for (section in parsed.sections.filterNot { it.unreleased }) {
            val label = section.label
            val version = section.version
            when {
                !section.wellFormed -> findings += ChangelogFinding(
                    section.line,
                    HEADING,
                    Severity.ERROR,
                    "\"## ${section.heading}\" is not a Keep a Changelog release heading.",
                    "Write it as \"## [${label ?: "x.y.z"}] - YYYY-MM-DD\" with the release date.",
                )
                version == null -> findings += ChangelogFinding(
                    section.line,
                    HEADING,
                    Severity.ERROR,
                    "\"$label\" in \"## ${section.heading}\" is not a version number.",
                    "Use the released version, e.g. \"## [1.2.3] - YYYY-MM-DD\".",
                )
                section.date == null -> findings += ChangelogFinding(
                    section.line,
                    HEADING,
                    Severity.ERROR,
                    "\"${section.dateText}\" in \"## ${section.heading}\" is not a real date.",
                    "Use the release date as YYYY-MM-DD.",
                )
                !version.isSemver -> findings += ChangelogFinding(
                    section.line,
                    NON_SEMVER,
                    Severity.WARNING,
                    "\"$label\" is not a semantic version, so it is ordered leniently: numeric parts first, pre-releases below their release.",
                    "Use x.y.z for new releases; leave old releases as they are.",
                )
            }
            if (label == null || version == null) continue
            val duplicateOf = seen[label] ?: seen.entries.firstOrNull { LenientVersion.parse(it.key) == version }?.value
            if (duplicateOf != null) {
                findings += ChangelogFinding(
                    section.line,
                    DUPLICATE,
                    Severity.ERROR,
                    "Version $label already has a section on line $duplicateOf.",
                    "Merge the two sections into one and delete this heading.",
                )
            } else if (previous != null && version > previous) {
                findings += ChangelogFinding(
                    section.line,
                    ORDER,
                    Severity.ERROR,
                    "Version $label comes after ${previous.text}, but sections must go from newest to oldest.",
                    "Move the ## [$label] section above the ## [${previous.text}] section.",
                )
            }
            seen.putIfAbsent(label, section.line)
            previous = version
        }
    }

    private fun checkCategories(parsed: ParsedChangelog, findings: MutableList<ChangelogFinding>) {
        for (section in parsed.sections) {
            for ((line, name) in section.categories) {
                if (name in KeepAChangelog.CATEGORIES) continue
                findings += ChangelogFinding(
                    line,
                    CATEGORY,
                    Severity.ERROR,
                    "\"### $name\" is not a Keep a Changelog category.",
                    "Use one of ${KeepAChangelog.CATEGORIES.joinToString(", ") { "### $it" }}.",
                )
            }
        }
    }

    private fun checkUncategorized(parsed: ParsedChangelog, findings: MutableList<ChangelogFinding>) {
        for (section in parsed.sections) {
            val entry = section.body.takeWhile { !ChangelogSection.CATEGORY.matches(it.value) }
                .firstOrNull { LIST_ITEM.matches(it.value) } ?: continue
            findings += ChangelogFinding(
                entry.index,
                UNCATEGORIZED,
                Severity.ERROR,
                "Entries of \"## ${section.heading}\" sit outside a ### category.",
                "Put them under ${KeepAChangelog.CATEGORIES.joinToString(", ") { "### $it" }}, whichever fits each one.",
            )
        }
    }

    private fun checkRemoved(
        parsed: ParsedChangelog,
        text: String,
        previous: String,
        previousTag: String,
        findings: MutableList<ChangelogFinding>,
    ) {
        val current = parsed.sections.mapNotNull { it.label }.toSet() + KeepAChangelog.headingVersions(text)
        val currentVersions = current.mapNotNull(LenientVersion::parse)
        for (old in KeepAChangelog.headingVersions(previous)) {
            if (old in current) continue
            val parsedOld = LenientVersion.parse(old)
            if (parsedOld != null && currentVersions.any { it == parsedOld }) continue
            findings += ChangelogFinding(
                1,
                REMOVED,
                Severity.ERROR,
                "The section for $old was in CHANGELOG.md at $previousTag but is missing now.",
                "Restore the ## [$old] - YYYY-MM-DD section; released entries are never deleted.",
            )
        }
    }
}
