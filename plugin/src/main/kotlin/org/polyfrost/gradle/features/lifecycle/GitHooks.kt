package org.polyfrost.gradle.features.lifecycle

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import org.polyfrost.gradle.features.FormatFeature

object GitHooks {
    const val PRE_COMMIT = "pre-commit"
    const val CHAINED = "pre-commit.chained"
    const val TASK = "polyPreCommit"

    private val shells = setOf("sh", "bash", "dash", "zsh", "ksh", "ash")

    sealed interface Plan {
        val text: String

        data class Create(override val text: String) : Plan

        data class Update(override val text: String) : Plan

        data class Insert(override val text: String) : Plan

        data class Wrap(override val text: String) : Plan

        data object Keep : Plan {
            override val text: String = ""
        }
    }

    fun line(projectDir: String, filesKey: String = FormatFeature.FILES_PROPERTY): String {
        val diff = buildList {
            add("git diff --cached --name-only --diff-filter=ACMR")
            if (projectDir.isNotEmpty()) add("--relative=${quote("$projectDir/")}")
            add("--")
            val prefix = if (projectDir.isEmpty()) "" else "$projectDir/"
            add(quote("${prefix}src/*.kt"))
            add(quote("${prefix}src/*.java"))
        }.joinToString(" ")
        val cd = if (projectDir.isEmpty()) "" else "cd ${quote(projectDir)} && "
        return "(files=\$($diff | tr '\\n' ',') && ${cd}exec ./gradlew --console=plain -q $TASK " +
            "\"-P$filesKey=\$files\") || exit \$?"
    }

    fun plan(existing: String?, line: String, symlink: Boolean = false): Plan {
        if (symlink) return if (existing != null && isManaged(existing)) Plan.Keep else Plan.Wrap(wrapper(line))
        if (existing == null || existing.isBlank()) return Plan.Create("#!/bin/sh\n$line\n")
        val eol = if ("\r\n" in existing) "\r\n" else "\n"
        val lines = existing.lines().toMutableList()
        val managed = lines.indexOfFirst { TASK in it }
        if (managed >= 0) {
            lines[managed] = line
            return Plan.Update(lines.joinToString(eol))
        }
        if (!isShell(lines.first())) return Plan.Wrap(wrapper(line))
        lines.add(if (lines.first().startsWith("#!")) 1 else 0, line)
        return Plan.Insert(lines.joinToString(eol))
    }

    fun isManaged(text: String) = text.lineSequence().any { TASK in it }

    fun isShell(firstLine: String): Boolean {
        if (!firstLine.startsWith("#!")) return true
        val parts = firstLine.removePrefix("#!").trim().split(Regex("\\s+"))
        val interpreter = parts.first().substringAfterLast('/')
        val program = if (interpreter == "env") parts.drop(1).firstOrNull { !it.startsWith("-") } else interpreter
        return program in shells
    }

    private fun wrapper(line: String) = "#!/bin/sh\n$line\nexec \"\$(dirname \"\$0\")/$CHAINED\" \"\$@\"\n"

    private fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"
}

@DisableCachingByDefault(because = "It writes into .git, outside the build.")
abstract class InstallGitHooksTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Internal
    abstract val filesKey: Property<String>

    @TaskAction
    fun install() {
        val root = rootDir.get().asFile.canonicalFile
        val top = git(root, "rev-parse", "--show-toplevel")?.let { File(it).canonicalFile } ?: throw GradleException(
            "${root.name} is not a git checkout, so there is nowhere to install hooks. Run git init first, or skip installGitHooks.",
        )
        val commonDir = git(root, "rev-parse", "--path-format=absolute", "--git-common-dir")
            ?: throw GradleException("git rev-parse --path-format=absolute failed. installGitHooks needs git 2.31 or newer.")
        val repoHooks = File(commonDir).resolve("hooks")
        val configured = hooksPath(root)
        val shared = configured?.takeUnless { it.first == "local" || it.first == "worktree" }
        val hooks = when {
            configured == null || shared != null -> repoHooks
            else -> File(configured.second).let { if (it.isAbsolute) it else top.resolve(it) }
        }
        val hook = hooks.resolve(GitHooks.PRE_COMMIT)
        val symlink = Files.isSymbolicLink(hook.toPath())
        val existing = if (symlink || hook.isFile) runCatching { hook.readText() }.getOrNull() else null
        val plan = GitHooks.plan(existing, GitHooks.line(root.relativeTo(top).invariantSeparatorsPath, filesKey.get()), symlink)
        if (plan == GitHooks.Plan.Keep) {
            logger.lifecycle("${hook.path} is a symlink to a hook that already runs ${GitHooks.TASK}, so it was left alone.")
            if (shared != null) warnShared(shared.first, File(shared.second))
            return
        }
        hooks.mkdirs()
        if (plan is GitHooks.Plan.Wrap) {
            val chained = hooks.resolve(GitHooks.CHAINED)
            if (Files.exists(chained.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                throw GradleException(
                    "${hook.path} was not written by polyfrost-gradle, and ${chained.name} is already taken, so there is nowhere to move it. " +
                        "Add ./gradlew ${GitHooks.TASK} to ${hook.name} by hand, or remove ${chained.name} if it is stale.",
                )
            }
            Files.move(hook.toPath(), chained.toPath(), LinkOption.NOFOLLOW_LINKS)
        }
        hook.writeText(plan.text, Charsets.UTF_8)
        hook.setExecutable(true)
        logger.lifecycle(
            when (plan) {
                is GitHooks.Plan.Create -> "Installed ${hook.path}."
                is GitHooks.Plan.Update -> "Updated the ${GitHooks.TASK} line in ${hook.path}."
                is GitHooks.Plan.Insert -> "Added ${GitHooks.TASK} to the top of your existing ${hook.path}. The rest of it still runs."
                is GitHooks.Plan.Wrap -> "Moved your existing hook to ${GitHooks.CHAINED}. ${hook.path} now runs ${GitHooks.TASK} first, then it."
                GitHooks.Plan.Keep -> ""
            } + " Each commit runs ./gradlew ${GitHooks.TASK}: the changelog check and Spotless on staged Kotlin files.",
        )
        if (shared != null) warnShared(shared.first, File(shared.second))
    }

    private fun warnShared(scope: String, dir: File) {
        val chain = "exec \"\$(git rev-parse --git-common-dir)/hooks/pre-commit\" \"\$@\""
        val state = if (dir.resolve(GitHooks.PRE_COMMIT).isFile) {
            "It runs only if ${dir.resolve(GitHooks.PRE_COMMIT).path} chains to the repo hook"
        } else {
            "${dir.path} has no pre-commit, so git will not run this hook until one there chains to it"
        }
        logger.warn(
            "core.hooksPath is set in your $scope git config to ${dir.path}, so git runs hooks from there for every repo. " +
                "The hook went into this repo instead, so other repos are not affected. $state, for example with: $chain",
        )
    }

    private fun hooksPath(root: File): Pair<String, String>? {
        val (code, output) = run(root, "config", "--show-scope", "--type=path", "--get", "core.hooksPath")
        return when (code) {
            0 -> output.substringBefore('\t') to output.substringAfter('\t')
            1 -> null
            else -> throw GradleException("git config --show-scope failed. installGitHooks needs git 2.31 or newer.")
        }
    }

    private fun git(root: File, vararg args: String): String? = run(root, *args).takeIf { it.first == 0 }?.second

    private fun run(root: File, vararg args: String): Pair<Int, String> {
        val out = ByteArrayOutputStream()
        val result = runCatching {
            exec.exec {
                workingDir = root
                commandLine(listOf("git") + args)
                standardOutput = out
                errorOutput = ByteArrayOutputStream()
                isIgnoreExitValue = true
            }
        }.getOrNull() ?: return -1 to ""
        return result.exitValue to out.toString(Charsets.UTF_8).trim()
    }
}
