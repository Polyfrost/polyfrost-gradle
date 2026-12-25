package org.polyfrost.gradle.features.publish

import java.io.File
import org.gradle.api.GradleException
import org.polyfrost.gradle.Severity

object ChangelogRequireEntry {
    const val RULE = "changelog.require-entry"
    const val BASE_REF_PROPERTY = "polyfrost.baseRef"
    const val BASE_REF_ENV = "GITHUB_BASE_REF"
    const val SKIP_PROPERTY = "polyfrost.skipChangelog"
    const val DESCRIPTION_ENV = "PULL_REQUEST_DESCRIPTION"
    const val SKIP_ADVICE = "or, when the change needs none, add a line \"Changelog skipped: <reason>\" to the pull request description, then push again or have the failed job rerun."
    private const val SOURCE_DIR = "src"
    private const val BUILD_SRC = "buildSrc"
    private val htmlComment = Regex("<!--.*?(-->|$)", RegexOption.DOT_MATCHES_ALL)
    private val skipLine = Regex(
        """^[ \t]*Changelog skipped:[ \t]*(?!<reason>)(\S.*?)[ \t]*$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
    )

    fun skipReason(description: String): String? = skipLine.find(description.replace(htmlComment, ""))?.groupValues?.get(1)

    fun isSource(path: String): Boolean {
        val segments = path.split('/')
        val dirs = segments.dropLast(1)
        return BUILD_SRC !in dirs && SOURCE_DIR in dirs
    }

    fun check(
        dir: File,
        baseRef: String,
        baseRefKey: String = BASE_REF_PROPERTY,
    ): ChangelogFinding? {
        val git = Git(dir)
        val base = listOf(baseRef, "origin/$baseRef").firstNotNullOfOrNull(git::commitOf)
            ?: throw GradleException(
                "The base ref \"$baseRef\" does not exist in this clone, so the changelog entry cannot be checked. " +
                    "Fetch it first (git fetch origin $baseRef), or pass -P$baseRefKey=<ref> with a ref that exists.",
            )
        val mergeBase = git.output("merge-base", base, "HEAD")
        val changed = git.output("diff", "--name-only", "--relative", mergeBase).lines() +
            git.output("ls-files", "--others", "--exclude-standard").lines()
        if (changed.none(::isSource)) return null

        val now = dir.resolve(KeepAChangelog.FILE).takeIf(File::isFile)?.readText(Charsets.UTF_8).orEmpty()
        val before = git.show(mergeBase, KeepAChangelog.FILE).orEmpty()
        val current = KeepAChangelog.parse(now)
        val previous = KeepAChangelog.parse(before)
        if (unreleased(current) != unreleased(previous)) return null
        val previousLabels = previous.sections.mapNotNull { it.label }.toSet()
        if (current.sections.any { it.label != null && it.label !in previousLabels }) return null

        return ChangelogFinding(
            current.sections.firstOrNull { it.unreleased }?.line ?: 1,
            RULE,
            Severity.ERROR,
            "Files in a $SOURCE_DIR/ directory changed since $baseRef, but the ## [${KeepAChangelog.UNRELEASED}] section did not.",
            "Add an entry under ## [${KeepAChangelog.UNRELEASED}] in ${KeepAChangelog.FILE}, $SKIP_ADVICE",
        )
    }

    private fun unreleased(changelog: ParsedChangelog): List<String> =
        changelog.sections.firstOrNull { it.unreleased }?.body?.map { it.value.trim() }?.filter(String::isNotEmpty).orEmpty()
}
