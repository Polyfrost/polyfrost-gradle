package org.polyfrost.gradle.features.format

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.ProblemReports

@DisableCachingByDefault(because = "Writing one small file is faster than caching it.")
abstract class SyncEditorconfigTask : DefaultTask() {
    @get:Input
    val content: String get() = Editorconfig.render()

    @get:OutputFile
    abstract val target: RegularFileProperty

    @TaskAction
    fun sync() {
        val file = target.get().asFile
        if (!Editorconfig.isStale(file)) return
        Editorconfig.sync(file)
        logger.lifecycle("Wrote ${file.name} from polyfrost-gradle. Commit it with your other changes.")
    }
}

@DisableCachingByDefault(because = "The check reads one small file.")
abstract class EditorconfigCheckTask : DefaultTask() {
    @get:Input
    val content: String get() = Editorconfig.render()

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val target: RegularFileProperty

    @get:Internal
    abstract val targetPath: RegularFileProperty

    @get:OutputFile
    abstract val problems: RegularFileProperty

    @TaskAction
    fun check() {
        val file = targetPath.get().asFile
        val stale = Editorconfig.isStale(file)
        val found = if (stale) listOf(problem(file.exists())) else emptyList()
        ProblemReports.write(problems.get().asFile, found)
        if (stale) throw GradleException("${found.single().message} ${found.single().fix}")
    }

    private fun problem(exists: Boolean) = Problem(
        path = Editorconfig.FILE,
        line = 0,
        tool = "polyfrost",
        rule = STALE_RULE,
        severity = Severity.ERROR,
        message = if (exists) {
            ".editorconfig differs from the one polyfrost-gradle ships, so IDEs and ktlint format differently from the build."
        } else {
            ".editorconfig is missing, so IDEs do not use the formatting the build checks."
        },
        fix = "Run ./gradlew syncEditorconfig (or ./gradlew polyFix) and commit the file. Do not edit it by hand: polyfrost-gradle owns it.",
    )

    companion object {
        const val STALE_RULE = "format.editorconfig"
    }
}
