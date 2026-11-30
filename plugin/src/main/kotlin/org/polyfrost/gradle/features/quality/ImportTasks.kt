package org.polyfrost.gradle.features.quality

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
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

@CacheableTask
abstract class UnusedImportReportTask : DefaultTask() {
    @get:Input
    abstract val node: Property<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceRoots: ConfigurableFileCollection

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun scan() {
        val files = sortedMapOf<String, List<ImportUsage>>()
        for (root in sourceRoots.files.filter(File::isDirectory)) {
            root.walkTopDown().filter(File::isFile).forEach { file ->
                val language = SourceLanguage.of(file) ?: return@forEach
                val path = "src/${root.name}/${file.relativeTo(root).invariantSeparatorsPath}"
                files[path] = UnusedImports.scan(file.readText(Charsets.UTF_8), language)
            }
        }
        UnusedImportIntersection.write(NodeImportReport(node.get(), files), report.get().asFile)
    }
}

@CacheableTask
abstract class UnusedImportCheckTask : DefaultTask() {
    @get:Input
    abstract val nodes: ListProperty<String>

    @get:Internal
    abstract val reportDir: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val reports: List<File> get() = nodes.get().map { reportDir.file("$it.json").get().asFile }

    @get:Input
    abstract val warnOnly: Property<Boolean>

    @get:OutputFile
    abstract val summary: RegularFileProperty

    @get:OutputFile
    abstract val problems: RegularFileProperty

    @TaskAction
    fun intersect() {
        val findings = UnusedImportIntersection.intersect(reports.map(UnusedImportIntersection::read))
        val lines = findings.map(UnusedImportFinding::message)
        ProblemReports.write(
            problems.get().asFile,
            findings.map {
                Problem(
                    it.path,
                    it.line,
                    "polyfrost",
                    QualityRules.UNUSED_IMPORT,
                    Severity.ERROR,
                    "${it.text} is unused on every Minecraft version that compiles it (${it.nodes.joinToString(", ")}).",
                    "Delete this import line.",
                )
            },
        )
        summary.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"), Charsets.UTF_8)
        }
        report(lines, warnOnly.get(), "import(s) unused on every Minecraft version")
    }
}

@CacheableTask
abstract class WildcardImportCheckTask : DefaultTask() {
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

    @TaskAction
    fun check() {
        val root = rootDir.get().asFile
        val found = sources.files.sorted().flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            WildcardImports.find(file.readText(Charsets.UTF_8)).map { import ->
                Problem(
                    path,
                    import.line,
                    "polyfrost",
                    QualityRules.WILDCARD_IMPORT,
                    Severity.ERROR,
                    "${import.text} is a wildcard import.",
                    "Import each name on its own line.",
                )
            }
        }
        ProblemReports.write(problems.get().asFile, found)
        val lines = found.map { "${it.path}:${it.line}: [${it.tool}:${it.rule}] ${it.message} -> ${it.fix}" }
        summary.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"), Charsets.UTF_8)
        }
        report(lines, warnOnly.get(), "wildcard import(s)")
    }
}

private fun DefaultTask.report(lines: List<String>, warnOnly: Boolean, what: String) {
    if (lines.isEmpty()) return
    if (warnOnly) {
        lines.forEach { logger.warn("w: $it") }
        return
    }
    throw GradleException("Found ${lines.size} $what:\n${lines.joinToString("\n")}")
}
