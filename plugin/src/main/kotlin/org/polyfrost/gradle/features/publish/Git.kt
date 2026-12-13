package org.polyfrost.gradle.features.publish

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.gradle.api.GradleException

data class GitResult(val exit: Int, val out: String, val err: String) {
    val ok: Boolean get() = exit == 0
}

class Git(private val dir: File) {
    fun run(vararg args: String, input: String? = null): GitResult {
        val process = try {
            ProcessBuilder(listOf("git", "-c", "core.quotepath=false") + args)
                .directory(dir)
                .start()
        } catch (e: IOException) {
            throw GradleException("Could not run git in $dir: ${e.message}. Install git and put it on PATH.", e)
        }
        process.outputStream.use { stream -> input?.let { stream.write(it.toByteArray(Charsets.UTF_8)) } }
        val out = process.inputStream.bufferedReader(Charsets.UTF_8)
        val err = process.errorStream.bufferedReader(Charsets.UTF_8)
        val outText = StringBuilder()
        val errText = StringBuilder()
        val errThread = Thread { errText.append(err.readText()) }.apply { start() }
        val outThread = Thread { outText.append(out.readText()) }.apply { start() }
        if (!process.waitFor(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
            throw GradleException("git ${args.joinToString(" ")} did not finish within $TIMEOUT_MINUTES minutes in $dir.")
        }
        outThread.join()
        errThread.join()
        return GitResult(process.exitValue(), outText.toString().trimEnd(), errText.toString().trimEnd())
    }

    fun output(vararg args: String): String {
        val result = run(*args)
        if (!result.ok) {
            throw GradleException("git ${args.joinToString(" ")} failed in $dir: ${result.err.ifBlank { result.out }}")
        }
        return result.out
    }

    fun outputOrNull(vararg args: String): String? = run(*args).takeIf { it.ok }?.out

    val isRepository: Boolean get() = run("rev-parse", "--is-inside-work-tree").let { it.ok && it.out == "true" }

    fun head(): String = output("rev-parse", "HEAD")

    fun commitOf(ref: String): String? = outputOrNull("rev-parse", "-q", "--verify", "$ref^{commit}")

    fun tagCommit(tag: String): String? = commitOf("refs/tags/$tag")

    fun status(): List<String> = output("status", "--porcelain").lines().filter(String::isNotBlank)

    fun lastTag(): String? = outputOrNull("describe", "--tags", "--abbrev=0", "HEAD")?.takeIf(String::isNotBlank)

    fun show(ref: String, path: String): String? = outputOrNull("show", "$ref:./$path")

    fun isAncestor(commit: String, of: String): Boolean = run("merge-base", "--is-ancestor", commit, of).ok

    fun defaultBranch(override: String?): String? {
        override?.takeIf(String::isNotBlank)?.let { return it.removePrefix("origin/") }
        outputOrNull("symbolic-ref", "-q", "--short", "refs/remotes/origin/HEAD")
            ?.takeIf { it.startsWith("origin/") }
            ?.let { return it.removePrefix("origin/") }
        val symref = try {
            outputOrNull("ls-remote", "--symref", "origin", "HEAD")
        } catch (e: GradleException) {
            null
        } ?: return null
        return symref.lines()
            .firstOrNull { it.startsWith("ref: refs/heads/") }
            ?.removePrefix("ref: refs/heads/")
            ?.substringBefore('\t')
            ?.trim()
    }

    companion object {
        private const val TIMEOUT_MINUTES = 5L
    }
}
