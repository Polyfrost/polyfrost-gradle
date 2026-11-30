package org.polyfrost.gradle.features.format

import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

object Gitattributes {
    const val FILE = ".gitattributes"

    fun render(): String = "* text=auto\n/gradlew text eol=lf\n*.bat text eol=crlf\n"

    data class Entry(val index: String, val path: String)

    fun parse(lsFilesEol: String): List<Entry> = lsFilesEol.lineSequence().filter { '\t' in it }.map { line ->
        val (info, path) = line.split('\t', limit = 2)
        Entry(info.trim().split(Regex("\\s+")).first(), path)
    }.toList()

    fun offenders(entries: List<Entry>): List<String> = entries.mapNotNull { entry ->
        val forcedText = entry.path == "gradlew" || entry.path.endsWith(".bat")
        when {
            entry.index == "i/crlf" || entry.index == "i/mixed" ->
                "${entry.path} is stored with ${entry.index.removePrefix("i/")} line endings"
            forcedText && entry.index != "i/lf" && entry.index != "i/none" ->
                "${entry.path} would be forced to text but git stores it as ${entry.index.removePrefix("i/")}"
            else -> null
        }
    }

    fun isManaged(text: String) = text.replace("\r\n", "\n") == render()
}

@DisableCachingByDefault(because = "It reads the live git index.")
abstract class SyncGitattributesTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val root = rootDir.get().asFile
        val file = root.resolve(Gitattributes.FILE)
        if (file.isFile) {
            if (!Gitattributes.isManaged(file.readText())) {
                logger.lifecycle(
                    "Left ${Gitattributes.FILE} alone: it has custom rules. To let polyfrost-gradle manage it, " +
                        "delete it and run ./gradlew syncGitattributes.",
                )
            }
            return
        }
        val listing = git(root, "ls-files", "--eol") ?: run {
            logger.lifecycle("Skipped ${Gitattributes.FILE}: ${root.name} is not a git checkout.")
            return
        }
        val offenders = Gitattributes.offenders(Gitattributes.parse(listing))
        if (offenders.isNotEmpty()) {
            logger.warn(
                "Skipped ${Gitattributes.FILE}: adding it would make git renormalise these files and show them as changed:\n" +
                    offenders.joinToString("\n") { "  $it" } +
                    "\nRun git add --renormalize . in its own commit first, then run ./gradlew syncGitattributes again.",
            )
            return
        }
        file.writeText(Gitattributes.render())
        logger.lifecycle("Wrote ${Gitattributes.FILE}. No tracked file changes line endings. Commit it with your other changes.")
    }

    private fun git(dir: File, vararg args: String): String? {
        val out = ByteArrayOutputStream()
        val result = runCatching {
            exec.exec {
                workingDir = dir
                commandLine("git", *args)
                standardOutput = out
                errorOutput = ByteArrayOutputStream()
                isIgnoreExitValue = true
            }
        }.getOrNull() ?: return null
        return if (result.exitValue == 0) out.toString(Charsets.UTF_8) else null
    }
}
