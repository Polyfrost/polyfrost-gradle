package org.polyfrost.gradle.features.lifecycle

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.polyfrost.gradle.RuleCatalog
import org.polyfrost.gradle.Severity

@DisableCachingByDefault(because = "It only collects and prints the reports of other tasks.")
abstract class PolyCheckReportTask : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val reports: ConfigurableFileCollection

    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val spotlessDir: DirectoryProperty

    @get:InputFiles
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val spotlessJavaDir: DirectoryProperty

    @get:Input
    abstract val githubActions: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val sarifCategory: Property<String>

    @get:OutputFile
    abstract val sarifOutput: RegularFileProperty

    @get:OutputFile
    abstract val summaryOutput: RegularFileProperty

    init {
        // while problems remain, every build prints them again, also when the checks that found them are up to date
        outputs.upToDateWhen { summaryOutput.get().asFile.let { it.isFile && it.readText(Charsets.UTF_8) == "${Summary.footer(emptyList())}\n" } }
    }

    @TaskAction
    fun report() {
        val root = rootDir.get().asFile
        val files = reports.files.filter(File::isFile).sortedBy { it.path }
        val own = files.filter { it.extension == "json" }.flatMap(ProblemReports::read) +
            spotlessDir.orNull?.let { SpotlessProblems.find(root, it.asFile) }.orEmpty() +
            spotlessJavaDir.orNull?.let { SpotlessProblems.find(root, it.asFile, SpotlessProblems.JAVA_RULE) }.orEmpty()
        val external = files.filter { it.extension == "sarif" }.mapNotNull { file ->
            val doc = runCatching { Sarif.read(file) }.onFailure { logger.warn("Skipping unreadable SARIF file $file: ${it.message}") }.getOrNull()
            doc?.let { "${file.parentFile.name}/${file.nameWithoutExtension}" to it }
        }
        val ownSarif = Sarif.fromProblems(own, RuleCatalog.all)
        Sarif.write(sarifOutput.get().asFile, Sarif.merge(listOf("polyfrost" to ownSarif) + external, sarifCategory.orNull))

        val problems = own + external.flatMap { (_, doc) -> Sarif.problems(doc, root) }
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
            val sourceText = source.readText(Charsets.UTF_8)
            val cleanText = clean.readText(Charsets.UTF_8)
            // spotlessApply already fixed it in this build
            if (sourceText == cleanText) return@mapNotNull null
            Problem(
                path = relative,
                line = firstDifference(sourceText, cleanText),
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
