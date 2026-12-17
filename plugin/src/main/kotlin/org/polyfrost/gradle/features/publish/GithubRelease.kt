package org.polyfrost.gradle.features.publish

import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.MppPlugin
import me.modmuss50.mpp.PublishModTask
import me.modmuss50.mpp.platforms.github.Github
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.tasks.TaskProvider

object GithubRelease {
    const val TASK = "publishGithub"
    private const val PLACEHOLDER_REPOSITORY = "dry-run/dry-run"
    private const val NO_CHANGELOG = "No changelog provided."
    private const val ORIGIN_CACHE = "polyfrost.githubOrigin"
    private val REMOTE = Regex("""^(?:[a-z][a-z0-9+.-]*://)?(?:[^@/]+@)?([^/:]+)(?::\d+)?[:/]([^/]+)/([^/]+?)(?:\.git)?/?$""", RegexOption.IGNORE_CASE)

    fun repositoryFrom(url: String): String? {
        val match = REMOTE.matchEntire(url.trim()) ?: return null
        val (host, owner, repo) = match.destructured
        if (!host.contains("github", ignoreCase = true)) return null
        return "$owner/$repo"
    }

    fun originRepository(project: Project): String? {
        val root = project.rootProject
        val extra = root.extensions.extraProperties
        if (extra.has(ORIGIN_CACHE)) return extra.get(ORIGIN_CACHE) as String?
        val url = try {
            Git(root.rootDir).outputOrNull("remote", "get-url", "origin")
        } catch (e: GradleException) {
            null
        }
        val repository = url?.let(::repositoryFrom)
        extra.set(ORIGIN_CACHE, repository)
        return repository
    }

    fun isUpload(task: Task): Boolean = task is PublishModTask && task.platform is Github

    fun parent(project: Project): TaskProvider<Task>? {
        val root = project.rootProject
        return if (TASK in root.tasks.names) root.tasks.named(TASK) else null
    }

    fun registerParent(root: Project, targets: PublishTargets, releaseVersion: () -> String, releaseName: () -> String) {
        if (!targets.github.enabled) return
        root.pluginManager.apply(MppPlugin::class.java)
        val mpp = root.extensions.getByType(ModPublishExtension::class.java)
        mpp.dryRun.set(targets.dryRun)
        val dir = root.rootDir
        mpp.github {
            version.set(root.provider { releaseVersion() })
            displayName.set(root.provider { "${releaseName()} ${releaseVersion()}" })
            changelog.set(root.provider { ChangelogSections.render(root, releaseVersion()) ?: NO_CHANGELOG })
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
            commitish.set(root.provider { Git(dir).commitOf("HEAD") ?: "HEAD" })
            tagName.set(root.provider { Release.tagName(releaseVersion()) })
            allowEmptyFiles.set(true)
        }
        root.tasks.named(TASK) {
            dependsOn(":${Release.PREFLIGHT_TASK}")
            mustRunAfter(root.tasks.matching { it.name == Release.TAG_TASK })
        }
    }
}
