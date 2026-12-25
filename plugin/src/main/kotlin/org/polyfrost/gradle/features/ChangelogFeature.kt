package org.polyfrost.gradle.features

import java.io.File
import java.time.LocalDate
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.polyfrost.gradle.CheckTier
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.ProblemReports
import org.polyfrost.gradle.features.publish.ChangelogFinding
import org.polyfrost.gradle.features.publish.ChangelogLint
import org.polyfrost.gradle.features.publish.ChangelogPatch
import org.polyfrost.gradle.features.publish.ChangelogRequireEntry
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.Git
import org.polyfrost.gradle.features.publish.KeepAChangelog
import org.polyfrost.gradle.features.publish.Release

object ChangelogFeature : Feature {
    override val name: String = "changelog"

    const val LINT_TASK = "changelogLint"
    const val REQUIRE_ENTRY_TASK = "changelogRequireEntry"
    const val VALIDATE_TASK = "validateChangelog"
    const val PATCH_TASK = "patchChangelog"
    private const val TOOL = "polyfrost"
    private const val GROUP = "changelog"

    override val rules: List<Rule> = listOf(
        Rule(
            ChangelogLint.TITLE,
            TOOL,
            Severity.ERROR,
            "CHANGELOG.md must start with the title \"# Changelog\".",
            "Make \"# Changelog\" the first line.",
        ),
        Rule(
            ChangelogLint.PRELUDE,
            TOOL,
            Severity.ERROR,
            "CHANGELOG.md needs the Keep a Changelog prelude, with its link to ${KeepAChangelog.FORMAT_URL}, between the title and the first section.",
            "Add the prelude from https://keepachangelog.com/en/1.1.0/ under the title.",
        ),
        Rule(
            ChangelogLint.UNRELEASED,
            TOOL,
            Severity.ERROR,
            "CHANGELOG.md needs a \"## [Unreleased]\" section above every release.",
            "Add \"## [Unreleased]\" right under the title and collect new entries there.",
        ),
        Rule(
            ChangelogLint.HEADING,
            TOOL,
            Severity.ERROR,
            "Release headings must read \"## [x.y.z] - YYYY-MM-DD\" with a real date.",
            "Rewrite the heading in that form; run ./gradlew patchChangelog to date [Unreleased] on release.",
        ),
        Rule(
            ChangelogLint.NON_SEMVER,
            TOOL,
            Severity.WARNING,
            "A release version is not x.y.z, so it is ordered leniently (numeric parts first, pre-releases below their release).",
            "Use x.y.z for new releases; old releases can stay as they are.",
        ),
        Rule(
            ChangelogLint.ORDER,
            TOOL,
            Severity.ERROR,
            "Release sections must go from the newest version to the oldest.",
            "Move the section to its place in descending version order.",
        ),
        Rule(
            ChangelogLint.DUPLICATE,
            TOOL,
            Severity.ERROR,
            "Each version, and [Unreleased], may only have one section.",
            "Merge the duplicate sections into one.",
        ),
        Rule(
            ChangelogLint.CATEGORY,
            TOOL,
            Severity.ERROR,
            "Only the Keep a Changelog categories are allowed: ${KeepAChangelog.CATEGORIES.joinToString()}.",
            "Rename the ### heading to the closest of those categories.",
        ),
        Rule(
            ChangelogLint.UNCATEGORIZED,
            TOOL,
            Severity.ERROR,
            "Every entry sits under a ### category heading.",
            "Move the entry under ### Added, ### Changed, ### Deprecated, ### Removed, ### Fixed or ### Security.",
        ),
        Rule(
            ChangelogLint.REMOVED,
            TOOL,
            Severity.ERROR,
            "A release section that was in CHANGELOG.md at the last git tag is missing now.",
            "Restore the section; released entries are never deleted.",
        ),
        Rule(
            ChangelogRequireEntry.RULE,
            TOOL,
            Severity.ERROR,
            "With -P${ChangelogRequireEntry.BASE_REF_PROPERTY} or ${ChangelogRequireEntry.BASE_REF_ENV} set, a change in any src/ directory outside buildSrc needs a new [Unreleased] entry.",
            "Add an entry under ## [Unreleased], ${ChangelogRequireEntry.SKIP_ADVICE}",
        ),
    )

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) =
        register(project, project.provider { Release.modVersion(project) })

    fun register(project: Project, version: Provider<String>) {
        ChangelogSections.install(project, version)
        val dir = project.rootDir
        val file = dir.resolve(KeepAChangelog.FILE)

        project.tasks.named(PATCH_TASK) {
            description = "Moves the [Unreleased] entries into a dated ## [<mod.version>] section and leaves the rest of CHANGELOG.md untouched."
            actions.clear()
            outputs.upToDateWhen { false }
            doLast {
                val text = file.takeIf(File::isFile)?.readText(Charsets.UTF_8)
                    ?: throw GradleException("There is no ${KeepAChangelog.FILE} to patch. Create it with a ## [${KeepAChangelog.UNRELEASED}] section first.")
                file.writeText(ChangelogPatch.patch(text, version.get(), LocalDate.now()), Charsets.UTF_8)
                logger.lifecycle("Moved [${KeepAChangelog.UNRELEASED}] into ## [${version.get()}] - ${LocalDate.now()} in ${KeepAChangelog.FILE}.")
            }
        }

        val lintProblems = PolyCheck.problemsFile(project, LINT_TASK)
        val lint = project.tasks.register(LINT_TASK) {
            group = GROUP
            description = "Checks that CHANGELOG.md follows Keep a Changelog and keeps every section from the last tag."
            outputs.file(lintProblems)
            // it also reads the changelog at the last git tag
            outputs.upToDateWhen { false }
            doLast { runLint(dir, file, lintProblems.asFile, logger::warn) }
        }
        PolyCheck.check(project, lint, CheckTier.SOURCE)

        val baseRef = PolyProperties.provider(project, ChangelogRequireEntry.BASE_REF_PROPERTY)
            .orElse(project.providers.environmentVariable(ChangelogRequireEntry.BASE_REF_ENV))
        val skip = project.provider { Release.flag(project, ChangelogRequireEntry.SKIP_PROPERTY) }
        val pullRequest = project.providers.environmentVariable(ChangelogRequireEntry.DESCRIPTION_ENV)
        val baseRefKey = PolyProperties.key(project, ChangelogRequireEntry.BASE_REF_PROPERTY)
        val skipKey = PolyProperties.key(project, ChangelogRequireEntry.SKIP_PROPERTY)
        val entryProblems = PolyCheck.problemsFile(project, REQUIRE_ENTRY_TASK)
        val requireEntry = project.tasks.register(REQUIRE_ENTRY_TASK) {
            group = GROUP
            description = "On pull requests, fails when a src/ directory changed but CHANGELOG.md [Unreleased] did not."
            outputs.file(entryProblems)
            outputs.upToDateWhen { false }
            doLast {
                val ref = baseRef.orNull?.takeIf(String::isNotBlank)
                val reason = pullRequest.orNull?.let(ChangelogRequireEntry::skipReason)
                val finding = when {
                    ref == null -> null.also { logger.info("No -P$baseRefKey or ${ChangelogRequireEntry.BASE_REF_ENV}; skipping.") }
                    skip.get() -> null.also { logger.lifecycle("Skipping the changelog entry check: -P$skipKey is set.") }
                    reason != null -> null.also { logger.lifecycle("Skipping the changelog entry check, as the pull request says: $reason") }
                    else -> ChangelogRequireEntry.check(dir, ref, baseRefKey)
                }
                writeProblems(entryProblems.asFile, listOfNotNull(finding))
                finding?.let { throw GradleException(it.format(KeepAChangelog.FILE)) }
            }
        }
        PolyCheck.check(project, requireEntry, CheckTier.SOURCE)

        project.tasks.register(VALIDATE_TASK) {
            group = GROUP
            description = "Checks that CHANGELOG.md has a dated, non-empty section for mod.version, as releasePreflight does."
            inputs.files(file).optional()
            doLast {
                val problems = Release.sectionProblems(file, version.get())
                if (problems.isNotEmpty()) throw GradleException(problems.joinToString("\n") { it.format() })
            }
        }
    }

    private fun writeProblems(out: File, findings: List<ChangelogFinding>) = ProblemReports.write(
        out,
        findings.map { Problem(KeepAChangelog.FILE, it.line, TOOL, it.rule, it.severity, it.message, it.fix) },
    )

    private fun runLint(dir: File, file: File, problems: File, warn: (String) -> Unit) {
        if (!file.isFile) {
            val missing = ChangelogFinding(
                1,
                ChangelogLint.TITLE,
                Severity.ERROR,
                "There is no ${KeepAChangelog.FILE}.",
                "Create ${KeepAChangelog.FILE} with \"${KeepAChangelog.TITLE}\" and a \"## [${KeepAChangelog.UNRELEASED}]\" section.",
            )
            writeProblems(problems, listOf(missing))
            throw GradleException(missing.format(KeepAChangelog.FILE))
        }
        val git = Git(dir)
        val tag = if (git.isRepository) git.lastTag() else null
        val previous = tag?.let { git.show(it, KeepAChangelog.FILE) }
        val findings = ChangelogLint.lint(file.readText(Charsets.UTF_8), previous, tag)
        writeProblems(problems, findings)
        findings.filter { it.severity == Severity.WARNING }.forEach { warn(it.format(KeepAChangelog.FILE)) }
        val errors = findings.filter { it.severity == Severity.ERROR }
        if (errors.isNotEmpty()) {
            throw GradleException(
                "${KeepAChangelog.FILE} has ${errors.size} problem(s):\n" + errors.joinToString("\n") { it.format(KeepAChangelog.FILE) },
            )
        }
    }
}
