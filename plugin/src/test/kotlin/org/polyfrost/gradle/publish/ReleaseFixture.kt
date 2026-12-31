package org.polyfrost.gradle.publish

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import org.gradle.testkit.runner.GradleRunner

class ReleaseFixture(root: File) {
    val dir: File = root.resolve("mod")
    val remote: File = root.resolve("remote.git")
    private val gitConfig: File = root.resolve("gitconfig")

    val env: Map<String, String> = System.getenv() + mapOf(
        "GIT_CONFIG_GLOBAL" to gitConfig.absolutePath,
        "GIT_CONFIG_NOSYSTEM" to "1",
        "GITHUB_BASE_REF" to "",
        "CI" to "",
        // hides the gh login of whoever runs the tests
        "GH_TOKEN" to "",
        "GITHUB_TOKEN" to "",
        "GH_CONFIG_DIR" to root.resolve("gh").absolutePath,
        "DBUS_SESSION_BUS_ADDRESS" to "unix:path=/nonexistent",
    )

    fun setUp(
        version: String = "1.0.0",
        changelog: String = CHANGELOG,
        toml: String = REAL_PUBLISH,
        rootScript: String = "",
        nodeScript: String = "",
        nodes: List<String> = listOf("26.3-fabric"),
    ) {
        dir.mkdirs()
        writeGitConfig()
        dir.resolve("settings.gradle.kts").writeText(
            """
            plugins { id("org.polyfrost.mod.settings") }
            polyfrost { versions(${nodes.joinToString { "\"$it\"" }}) }
            """.trimIndent(),
        )
        dir.resolve("stonecutter.gradle.kts").writeText(
            """
            plugins {
                id("dev.kikugie.stonecutter")
                id("org.polyfrost.mod.root")
            }
            stonecutter active "${nodes.last()}"
            $rootScript
            """.trimIndent(),
        )
        dir.resolve("build.gradle.kts").writeText(nodeScript)
        writeToml(version, toml)
        dir.resolve("CHANGELOG.md").writeText(changelog)
        dir.resolve("src/main/java/example").mkdirs()
        dir.resolve("src/main/java/example/Example.java").writeText("package example;\n\npublic class Example {}\n")
        push()
    }

    // the layout of a build with its own mod setup: a library next to a Stonecutter controller, and one node that uploads nothing
    fun setUpStandalone(
        github: String = "",
        hook: Boolean = true,
        rootScript: String = "",
        libraryScript: String = "",
        nodeScript: String = "",
        curseforge: String = "",
    ) {
        dir.mkdirs()
        writeGitConfig()
        dir.resolve("gradle.properties").writeText(
            "version=1.0.0\npublish.modrinth=abcdefgh\npublish.curseforge=$curseforge\npublish.github=$github\n",
        )
        dir.resolve("settings.gradle.kts").writeText(
            """
            plugins { id("dev.kikugie.stonecutter") }
            ${HOOK.takeIf { hook }.orEmpty()}
            rootProject.name = "Example"
            include(":library")
            stonecutter {
                create("minecraft") {
                    versions("26.1", "26.2", "26.3")
                    vcsVersion = "26.3"
                }
            }
            """.trimIndent(),
        )
        dir.resolve("build.gradle.kts").writeText("plugins { id(\"org.polyfrost.release\") }\n$rootScript\n")
        dir.resolve("library").mkdirs()
        dir.resolve("library/build.gradle.kts").writeText(libraryScript)
        dir.resolve("minecraft").mkdirs()
        dir.resolve("minecraft/stonecutter.gradle.kts").writeText(
            "plugins { id(\"dev.kikugie.stonecutter\") }\nstonecutter active \"26.3\"\n",
        )
        dir.resolve("minecraft/build.gradle.kts").writeText(
            """
            plugins {
                java
                id("org.polyfrost.quality")
            }
            // releases skip mavenLocal, and the version under test may not be on the Polyfrost Maven yet
            configurations.configureEach { exclude(group = "org.polyfrost.gradle") }
            if (project.name != "26.2") {
                polyfrost {
                    publishing {
                        file = tasks.jar.flatMap { it.archiveFile }
                        loader = "fabric"
                        minecraftVersions(project.name)
                    }
                }
            }
            """.trimIndent() + "\n$nodeScript\n",
        )
        dir.resolve("CHANGELOG.md").writeText(CHANGELOG)
        push()
    }

    private fun push() {
        dir.resolve(".gitignore").writeText("build/\n.gradle/\n.kotlin/\n.editorconfig\n")
        git("init", "-q")
        commitAll("Initial")
        gitIn(remote.parentFile, "init", "-q", "--bare", remote.name)
        git("remote", "add", "origin", remote.absolutePath)
        git("push", "-q", "-u", "origin", "main")
        git("remote", "set-head", "origin", "main")
    }

    private fun writeGitConfig() {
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

    fun runner(vararg args: String): GradleRunner = runnerWithoutIsolation(*args, "--isolated-projects")

    fun runnerWithoutIsolation(vararg args: String): GradleRunner = GradleRunner.create()
        .withProjectDir(dir)
        .withPluginClasspath()
        .withEnvironment(env)
        .withArguments(*args, "--configuration-cache", "--stacktrace")

    companion object {
        const val HOOK = "gradle.lifecycle.beforeProject { if (path != \":\") pluginManager.apply(\"org.polyfrost.release.project\") }"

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

        // port 1 on the loopback address refuses every connection
        val REFUSED_MODRINTH = """
            maxRetries = 1
            modrinth {
                apiEndpoint = "http://127.0.0.1:1"
                accessToken = "fake-token"
                projectId = "abcdefgh"
                minecraftVersions.add("26.3")
            }
        """.trimIndent()

        // accepts every upload and has nothing to download
        fun <T> withRepository(action: (String) -> T): T {
            val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
            server.createContext("/") { exchange ->
                exchange.requestBody.readAllBytes()
                exchange.sendResponseHeaders(if (exchange.requestMethod == "PUT") 201 else 404, -1)
                exchange.close()
            }
            server.start()
            try {
                return action("http://127.0.0.1:${server.address.port}/")
            } finally {
                server.stop(0)
            }
        }

        fun mavenNode(url: String, extra: String = "") = """
            plugins { `maven-publish` }
            publishing {
                publications.create<MavenPublication>("lib") {
                    groupId = "org.polyfrost"
                    artifactId = "example"
                    version = "1.0.0"
                    artifact(rootDir.resolve("CHANGELOG.md")) { extension = "md" }
                }
                repositories.maven("$url") {
                    name = "fixture"
                    isAllowInsecureProtocol = true
                }
            }
            $extra
        """.trimIndent()
    }
}
