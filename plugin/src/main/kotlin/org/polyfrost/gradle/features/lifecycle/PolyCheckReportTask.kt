package org.polyfrost.gradle.features.lifecycle

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.polyfrost.gradle.RuleCatalog
import org.polyfrost.gradle.Severity

@DisableCachingByDefault(because = "It only collects and prints the reports of other tasks.")
abstract class PolyCheckReportTask : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Internal
    abstract val problemsDir: DirectoryProperty

    @get:Internal
    abstract val sarifDir: DirectoryProperty

    @get:Internal
    abstract val spotlessDir: DirectoryProperty

    @get:Internal
    abstract val spotlessJavaDir: DirectoryProperty

    @get:Input
    abstract val scopes: ListProperty<String>

    @get:Input
    abstract val githubActions: Property<Boolean>

    @get:OutputFile
    abstract val sarifOutput: RegularFileProperty

    @get:OutputFile
    abstract val summaryOutput: RegularFileProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun report() {
        val root = rootDir.get().asFile
        val scopeNames = scopes.get()
        val own = scopeNames.flatMap { scope -> jsonFiles(problemsDir.get().asFile.resolve(scope), "json") }.flatMap(ProblemReports::read) +
            SpotlessProblems.find(root, spotlessDir.get().asFile) +
            SpotlessProblems.find(root, spotlessJavaDir.get().asFile, SpotlessProblems.JAVA_RULE)
        val external = scopeNames.flatMap { scope -> jsonFiles(sarifDir.get().asFile.resolve(scope), "sarif") }
            .mapNotNull { file -> runCatching { Sarif.read(file) }.onFailure { logger.warn("Skipping unreadable SARIF file $file: ${it.message}") }.getOrNull() }
        val ownSarif = Sarif.fromProblems(own, RuleCatalog.all)
        Sarif.write(sarifOutput.get().asFile, Sarif.merge(listOf(ownSarif) + external))

        val problems = own + external.flatMap { Sarif.problems(it, root) }
        val lines = Summary.lines(problems)
        val footer = Summary.footer(problems)
        summaryOutput.get().asFile.apply {
            parentFile.mkdirs()
            writeText((lines + footer).joinToString("\n", postfix = "\n"), Charsets.UTF_8)
        }
        lines.forEach { logger.lifecycle(it) }
        logger.lifecycle(footer)
        if (problems.isNotEmpty()) {
            logger.lifecycle("SARIF: ${sarifOutput.get().asFile.relativeToOrSelf(root).invariantSeparatorsPath}")
        }
        if (githubActions.get()) problems.forEach { println(GithubAnnotations.command(it)) }
    }

    private fun jsonFiles(dir: File, extension: String): List<File> =
        dir.walkTopDown().filter { it.isFile && it.extension == extension }.sortedBy { it.path }.toList()
}

object SpotlessProblems {
    const val RULE = "format.ktlint"
    const val JAVA_RULE = "format.java"

    fun find(root: File, cleanDir: File, rule: String = RULE): List<Problem> {
        val style = if (rule == JAVA_RULE) "Eclipse formatter settings" else "ktlint config"
        if (!cleanDir.isDirectory) return emptyList()
        return cleanDir.walkTopDown().filter { it.isFile }.sortedBy { it.path }.mapNotNull { clean ->
            val relative = clean.relativeTo(cleanDir).invariantSeparatorsPath
            val source = root.resolve(relative)
            if (!source.isFile) return@mapNotNull null
            Problem(
                path = relative,
                line = firstDifference(source.readText(Charsets.UTF_8), clean.readText(Charsets.UTF_8)),
                tool = "spotless",
                rule = rule,
                severity = Severity.ERROR,
                message = "This file does not match polyfrost-gradle's $style.",
                fix = "Run ./gradlew spotlessApply (or ./gradlew polyFix) and commit the result.",
            )
        }.toList()
    }

    fun firstDifference(source: String, clean: String): Int {
        val a = source.lines()
        val b = clean.lines()
        val index = a.indices.firstOrNull { it >= b.size || a[it] != b[it] } ?: minOf(a.size, b.size)
        return index + 1
    }
}

object GithubAnnotations {
    fun command(problem: Problem): String {
        val level = if (problem.severity == Severity.ERROR) "error" else "warning"
        val props = buildList {
            add("file=${property(problem.path)}")
            if (problem.line > 0) add("line=${problem.line}")
            add("title=${property("${problem.tool}:${problem.rule}")}")
        }.joinToString(",")
        val message = listOf(problem.message, problem.fix).filter { it.isNotBlank() }.joinToString(" -> ")
        return "::$level $props::${data(message)}"
    }

    private fun data(value: String) = value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")

    private fun property(value: String) = data(value).replace(":", "%3A").replace(",", "%2C")
}
