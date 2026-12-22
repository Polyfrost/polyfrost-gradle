package org.polyfrost.gradle.features.publish

import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.MppPlugin
import me.modmuss50.mpp.PublishModTask
import me.modmuss50.mpp.platforms.github.Github
import me.modmuss50.mpp.platforms.github.GithubOptions
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.polyfrost.gradle.BuildState
import org.polyfrost.gradle.PolyfrostReleasePlugin

class GithubParent(val options: GithubOptions, val result: Provider<RegularFile>)

object GithubRelease {
    const val TASK = "publishGithub"
    private const val PLACEHOLDER_REPOSITORY = "dry-run/dry-run"
    private const val NO_CHANGELOG = "No changelog provided."
    private val REMOTE = Regex("""^(?:[a-z][a-z0-9+.-]*://)?(?:[^@/]+@)?([^/:]+)(?::\d+)?[:/]([^/]+)/([^/]+?)(?:\.git)?/?$""", RegexOption.IGNORE_CASE)

    fun repositoryFrom(url: String): String? {
        val match = REMOTE.matchEntire(url.trim()) ?: return null
        val (host, owner, repo) = match.destructured
        if (!host.contains("github", ignoreCase = true)) return null
        return "$owner/$repo"
    }

    fun originRepository(project: Project): String? = git(project, "remote", "get-url", "origin")?.let(::repositoryFrom)

    // providers.exec keeps git a configuration cache input instead of an untracked process
    private fun git(project: Project, vararg args: String): String? {
        val result = project.providers.exec {
            commandLine(listOf("git", "-c", "core.quotepath=false") + args)
            workingDir(project.rootDir)
            isIgnoreExitValue = true
        }
        return try {
            result.standardOutput.asText.get().trim().takeIf { result.result.get().exitValue == 0 }
        } catch (e: GradleException) {
            null
        }
    }

    // GithubOptions.parent does the same, but it needs the parent task, and isolated projects forbid using another project's
    fun join(project: Project, github: Github, parent: GithubParent) {
        github.releaseResult.set(parent.result)
        github.version.set(parent.options.version)
        github.changelog.set(parent.options.changelog)
        github.type.set(parent.options.type)
        github.displayName.set(parent.options.displayName)
        github.repository.set(parent.options.repository)
        github.commitish.set(parent.options.commitish)
        github.tagName.set(parent.options.tagName)
        project.tasks.withType(PublishModTask::class.java).configureEach { if (platform === github) dependsOn(":$TASK") }
    }

    // org.polyfrost.release registers the release before it knows whether any project uploads to it
    fun isUnused(state: BuildState, task: PublishModTask): Boolean =
        PolyfrostReleasePlugin.ID in state.rootPlugins && !state.managedUploads && task.platform === state.githubParent?.options

    fun registerParent(root: Project, targets: PublishTargets, releaseVersion: () -> String, releaseName: () -> String) {
        if (!targets.github.enabled) return
        root.pluginManager.apply(MppPlugin::class.java)
        val mpp = root.extensions.getByType(ModPublishExtension::class.java)
        mpp.dryRun.set(targets.dryRun)
        mpp.github {
            version.set(root.provider { releaseVersion() })
            displayName.set(root.provider { "${releaseName()} ${releaseVersion()}" })
            changelog.set(root.provider { ChangelogSections.render(root.rootDir, releaseVersion()) ?: NO_CHANGELOG })
            type.set(
                root.provider {
                    when (ReleaseTypes.of(releaseVersion())) {
                        ReleaseType.STABLE -> mpp.STABLE
                        ReleaseType.BETA -> mpp.BETA
                        ReleaseType.ALPHA -> mpp.ALPHA
                    }
                },
            )
            accessToken.set(if (targets.dryRun) "" else targets.github.token.orEmpty())
            repository.set(targets.github.projectId ?: PLACEHOLDER_REPOSITORY)
            commitish.set(root.provider { git(root, "rev-parse", "-q", "--verify", "HEAD^{commit}") ?: "HEAD" })
            tagName.set(root.provider { Release.tagName(releaseVersion()) })
            allowEmptyFiles.set(true)
            BuildState.of(root).githubParent = GithubParent(this, root.layout.buildDirectory.file("publishMods/$TASK.json"))
        }
        root.tasks.named(TASK) {
            dependsOn(":${Release.PREFLIGHT_TASK}")
            mustRunAfter(root.tasks.matching { it.name == Release.TAG_TASK })
        }
    }
}
