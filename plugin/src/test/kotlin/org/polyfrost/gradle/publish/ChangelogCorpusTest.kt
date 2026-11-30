package org.polyfrost.gradle.publish

import java.io.File
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.publish.ChangelogLint
import org.polyfrost.gradle.features.publish.Git
import org.polyfrost.gradle.features.publish.KeepAChangelog

@EnabledIfEnvironmentVariable(named = ChangelogCorpusTest.ENV, matches = ".+")
class ChangelogCorpusTest {
    @Test
    fun `every changelog in the corpus passes changelogLint`() {
        val root = File(System.getenv(ENV))
        val repos = System.getenv(REPOS_ENV)?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)
            ?: root.listFiles().orEmpty().filter { it.resolve(KeepAChangelog.FILE).isFile }.map { it.name }.sorted()
        val failures = mutableListOf<String>()
        for (name in repos) {
            val dir = root.resolve(name)
            val file = dir.resolve(KeepAChangelog.FILE)
            if (!file.isFile) {
                failures += "$name: no ${KeepAChangelog.FILE}"
                println("$name: MISSING")
                continue
            }
            val git = Git(dir)
            val tag = if (git.isRepository) git.lastTag() else null
            val previous = tag?.let { git.show(it, KeepAChangelog.FILE) }
            val findings = ChangelogLint.lint(file.readText(Charsets.UTF_8), previous, tag)
            val errors = findings.count { it.severity == Severity.ERROR }
            val warnings = findings.count { it.severity == Severity.WARNING }
            val status = if (errors == 0) "PASS" else "FAIL"
            println("$name: $status ($errors errors, $warnings warnings, last tag ${tag ?: "none"})")
            findings.forEach { println("  ${it.format("$name/${KeepAChangelog.FILE}")}") }
            if (errors > 0) failures += "$name: $errors errors"
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    companion object {
        const val ENV = "POLYFROST_CHANGELOG_CORPUS"
        const val REPOS_ENV = "POLYFROST_CHANGELOG_REPOS"
    }
}
