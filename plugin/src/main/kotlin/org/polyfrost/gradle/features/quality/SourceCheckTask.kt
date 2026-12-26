package org.polyfrost.gradle.features.quality

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.ProblemReports

/**
 * A check that reads each source file on its own and reports problems by line.
 */
@CacheableTask
abstract class SourceCheckTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Input
    abstract val warnOnly: Property<Boolean>

    @get:OutputFile
    abstract val summary: RegularFileProperty

    @get:OutputFile
    abstract val problems: RegularFileProperty

    protected abstract fun what(): String

    protected abstract fun scan(path: String, file: File): List<Problem>

    @TaskAction
    fun check() {
        val root = rootDir.get().asFile
        val found = sources.files.sorted().flatMap { file -> scan(file.relativeTo(root).invariantSeparatorsPath, file) }
        ProblemReports.write(problems.get().asFile, found)
        val lines = found.map { "${it.path}:${it.line}: [${it.tool}:${it.rule}] ${it.message} -> ${it.fix}" }
        summary.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"), Charsets.UTF_8)
        }
        report(lines, warnOnly.get(), what())
    }
}

@CacheableTask
abstract class SuppressionReasonCheckTask : SourceCheckTask() {
    override fun what(): String = "suppression(s) without a reason"

    override fun scan(path: String, file: File): List<Problem> =
        SuppressionReasons.find(file.readText(Charsets.UTF_8), language(file)).map { suppression ->
            Problem(
                path,
                suppression.line,
                "polyfrost",
                QualityRules.SUPPRESSION_REASON,
                Severity.ERROR,
                "${suppression.text} has no comment saying why the warning is wrong here.",
                "Fix the code so the warning goes away, or add a short comment on the line above or at the end of the line.",
            )
        }
}

@CacheableTask
abstract class InlineStonecutterCheckTask : SourceCheckTask() {
    override fun what(): String = "Stonecutter comment(s) in the middle of a line"

    override fun scan(path: String, file: File): List<Problem> =
        InlineStonecutter.find(file.readText(Charsets.UTF_8), language(file)).map { comment ->
            Problem(
                path,
                comment.line,
                "polyfrost",
                QualityRules.INLINE_STONECUTTER,
                Severity.ERROR,
                "${comment.text} is in the middle of a line.",
                "Put a replacement such as //~ if >= 1.21 'a' -> 'b' on the line above, or split the code into a condition over several lines.",
            )
        }
}

private fun language(file: File): SourceLanguage = if (file.extension == "java") SourceLanguage.JAVA else SourceLanguage.KOTLIN

internal fun DefaultTask.report(lines: List<String>, warnOnly: Boolean, what: String) {
    if (lines.isEmpty()) return
    if (warnOnly) {
        lines.forEach { logger.warn("w: $it") }
        return
    }
    throw GradleException("Found ${lines.size} $what:\n${lines.joinToString("\n")}")
}
