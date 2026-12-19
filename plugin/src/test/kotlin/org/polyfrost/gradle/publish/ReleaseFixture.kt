package org.polyfrost.gradle.publish

import java.io.File
import java.util.concurrent.TimeUnit
import org.gradle.testkit.runner.GradleRunner

// releasePreflight and tagRelease read other projects' tasks, so only the changelog tests use isolated projects
class ReleaseFixture(root: File, private val isolatedProjects: Boolean = false) {
    val dir: File = root.resolve("mod")
    val remote: File = root.resolve("remote.git")
    private val gitConfig: File = root.resolve("gitconfig")

    val env: Map<String, String> = System.getenv() + mapOf(
        "GIT_CONFIG_GLOBAL" to gitConfig.absolutePath,
        "GIT_CONFIG_NOSYSTEM" to "1",
        "GITHUB_BASE_REF" to "",
        "CI" to "",
    )

    fun setUp(
        version: String = "1.0.0",
        changelog: String = CHANGELOG,
        toml: String = REAL_PUBLISH,
        rootScript: String = "",
    ) {
        dir.mkdirs()
        gitConfig.writeText(
            """
            [user]
                name = Test
                email = test@example.com
            [init]
                defaultBranch = main
            [commit]
                gpgsign = false
            [tag]
                gpgSign = false
            [core]
                autocrlf = false
            """.trimIndent(),
        )
        dir.resolve("settings.gradle.kts").writeText(
            """
            plugins { id("org.polyfrost.mod.settings") }
            polyfrost { versions("26.3-fabric") }
            """.trimIndent(),
        )
        dir.resolve("stonecutter.gradle.kts").writeText(
            """
            plugins {
                id("dev.kikugie.stonecutter")
                id("org.polyfrost.mod.root")
            }
            stonecutter active "26.3-fabric"
            $rootScript
            """.trimIndent(),
        )
        dir.resolve("build.gradle.kts").writeText("")
        writeToml(version, toml)
        dir.resolve("CHANGELOG.md").writeText(changelog)
        dir.resolve("src/main/java/example").mkdirs()
        dir.resolve("src/main/java/example/Example.java").writeText("package example;\n\npublic class Example {}\n")
        dir.resolve(".gitignore").writeText("build/\n.gradle/\n.kotlin/\nversions/*/build/\n")
        git("init", "-q")
        commitAll("Initial")
        gitIn(remote.parentFile, "init", "-q", "--bare", remote.name)
        git("remote", "add", "origin", remote.absolutePath)
        git("push", "-q", "-u", "origin", "main")
        git("remote", "set-head", "origin", "main")
    }

    fun writeToml(version: String, toml: String = REAL_PUBLISH) {
        dir.resolve("stonecutter.properties.toml").writeText(
            """
            mod.id = "example"
            mod.name = "Example"
            mod.group = "org.polyfrost"
            mod.version = "$version"
            $toml
            """.trimIndent(),
        )
    }

    fun commitAll(message: String) {
        git("add", "-A")
        git("commit", "-q", "-m", message)
    }

    fun git(vararg args: String): String = gitIn(dir, *args)

    fun remoteGit(vararg args: String): String = gitIn(remote, *args)

    fun gitIn(where: File, vararg args: String): String {
        val process = ProcessBuilder(listOf("git") + args)
            .directory(where)
            .redirectErrorStream(true)
            .also { it.environment().putAll(env) }
            .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(60, TimeUnit.SECONDS)) { "git ${args.joinToString(" ")} timed out" }
        check(process.exitValue() == 0) { "git ${args.joinToString(" ")} failed:\n$output" }
        return output.trim()
    }

    fun gitOrNull(vararg args: String): String? = runCatching { git(*args) }.getOrNull()

    fun runner(vararg args: String): GradleRunner = GradleRunner.create()
        .withProjectDir(dir)
        .withPluginClasspath()
        .withEnvironment(env)
        .withArguments(listOf(*args, "--configuration-cache", "--stacktrace") + listOfNotNull("--isolated-projects".takeIf { isolatedProjects }))

    companion object {
        const val TOKEN = "-Ppolyfrost.modrinth.token=fake-token"

        const val REAL_PUBLISH = "publish.modrinth = \"abcdefgh\"\npublish.curseforge = \"\"\npublish.github = \"\""

        val CHANGELOG = """
            # Changelog

            The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

            ## [Unreleased]

            ## [1.0.0] - 2026-11-20

            ### Fixed

            - Fixed the sprint toggle

            ## [0.9.0] - 2026-10-01

            ### Added

            - First release
        """.trimIndent() + "\n"
    }
}
