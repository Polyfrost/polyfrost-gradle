package org.polyfrost.gradle.lifecycle

import java.io.File
import java.util.concurrent.TimeUnit
import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class GitHooksFunctionalTest {
    @TempDir
    lateinit var root: File

    private val repo by lazy { root.resolve("repo") }
    private val mod by lazy { repo.resolve("mods/example") }
    private val gitConfig by lazy { root.resolve("gitconfig") }
    private val env by lazy {
        System.getenv() + mapOf("GIT_CONFIG_GLOBAL" to gitConfig.absolutePath, "GIT_CONFIG_NOSYSTEM" to "1")
    }

    private fun setUp(globalConfig: String = "") {
        gitConfig.writeText(
            "[user]\n\tname = Test\n\temail = test@example.com\n[commit]\n\tgpgsign = false\n[core]\n\tautocrlf = false\n$globalConfig",
        )
        mod.mkdirs()
        mod.resolve("settings.gradle.kts").writeText("plugins { id(\"org.polyfrost.mod.settings\") }\npolyfrost { versions(\"26.3-fabric\") }\n")
        mod.resolve("stonecutter.gradle.kts").writeText(
            "plugins {\n    id(\"dev.kikugie.stonecutter\")\n    id(\"org.polyfrost.mod.root\")\n}\nstonecutter active \"26.3-fabric\"\n",
        )
        mod.resolve("build.gradle.kts").writeText("")
        mod.resolve("stonecutter.properties.toml").writeText(
            "mod.id = \"example\"\nmod.name = \"Example\"\nmod.group = \"org.polyfrost\"\nmod.version = \"1.0.0\"\n",
        )
        mod.resolve("gradlew").apply {
            writeText("#!/bin/sh\nprintf '%s\\n' \"\$@\" > gradle-args\n[ -f gradle-fails ] && exit 3\nexit 0\n")
            setExecutable(true)
        }
        git("init", "-q")
    }

    private fun install(): String = GradleRunner.create()
        .withProjectDir(mod)
        .withPluginClasspath()
        .withEnvironment(env)
        .withArguments("installGitHooks", "--configuration-cache", "--isolated-projects", "--stacktrace")
        .build()
        .output

    private fun git(vararg args: String): Pair<Int, String> {
        val process = ProcessBuilder(listOf("git") + args)
            .directory(repo)
            .redirectErrorStream(true)
            .also { it.environment().putAll(env) }
            .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(60, TimeUnit.SECONDS)) { "git ${args.joinToString(" ")} timed out" }
        return process.exitValue() to output
    }

    private fun commit(file: String): Pair<Int, String> {
        repo.resolve(file).apply { parentFile.mkdirs() }.writeText("class A\n")
        git("add", file)
        return git("commit", "-q", "-m", "Change $file")
    }

    @Test
    fun `an existing shell hook keeps running after the plugin's check`() {
        setUp()
        val hook = repo.resolve(".git/hooks/pre-commit")
        hook.writeText("#!/bin/sh\necho ran >> \"\$(git rev-parse --show-toplevel)/user-hook-ran\"\n")
        install()
        val output = install()
        assertTrue("Updated the polyPreCommit line" in output, output)
        assertEquals(1, hook.readText().lines().count { "polyPreCommit" in it }, hook.readText())

        val (code, log) = commit("mods/example/src/main/kotlin/A.kt")
        assertEquals(0, code, log)
        val args = mod.resolve("gradle-args").readText().lines()
        assertTrue("polyPreCommit" in args, args.toString())
        assertTrue("-Ppolyfrost.format.files=src/main/kotlin/A.kt," in args, args.toString())
        assertTrue(repo.resolve("user-hook-ran").isFile)

        mod.resolve("gradle-fails").writeText("")
        val (failed, failLog) = commit("mods/example/src/main/kotlin/B.kt")
        assertNotEquals(0, failed, failLog)
        assertEquals(1, repo.resolve("user-hook-ran").readText().lines().count { it == "ran" })
    }

    @Test
    fun `a global hooks path is left alone and the hook goes into the repo`() {
        val shared = root.resolve("shared-hooks").apply { mkdirs() }
        setUp("[core]\n\thooksPath = ${shared.invariantSeparatorsPath}\n")
        val output = install()
        assertTrue("core.hooksPath is set in your global git config" in output, output)
        assertTrue("has no pre-commit, so git will not run this hook" in output, output)
        assertFalse(shared.resolve("pre-commit").exists())
        assertTrue("polyPreCommit" in repo.resolve(".git/hooks/pre-commit").readText())
    }
}
