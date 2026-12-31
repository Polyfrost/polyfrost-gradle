package org.polyfrost.gradle.features.publish

import java.io.Serializable
import java.net.URI
import java.util.concurrent.Callable
import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.PublishModTask
import me.modmuss50.mpp.platforms.curseforge.Curseforge
import me.modmuss50.mpp.platforms.github.Github
import me.modmuss50.mpp.platforms.modrinth.Modrinth
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.api.tasks.StopExecutionException
import org.polyfrost.gradle.BuildState
import org.polyfrost.gradle.PolyProperties

enum class UploadKind { MOD, GITHUB, MAVEN, LIFECYCLE }

/**
 * A publish task in the build. When [skipped] is set, the release goes on without it, for the reason it gives.
 */
data class Upload(val path: String, val kind: UploadKind, val dryRun: Boolean, val url: URI?, val skipped: String? = null) : Serializable {
    val isMod: Boolean get() = skipped == null && (kind == UploadKind.MOD || kind == UploadKind.GITHUB)
    val isLive: Boolean get() = if (kind == UploadKind.MAVEN) url != null && url.scheme != "file" else isMod && !dryRun
}

object Uploads {
    const val PREPARE_TASK = "prepareRelease"
    private val LIFECYCLE = setOf(ModPublishSetup.PUBLISH_MODRINTH, ModPublishSetup.PUBLISH_CURSEFORGE, "publish")

    // isolated projects let a project look at its own tasks only, so each one leaves what the root's tasks need in BuildState
    fun record(project: Project) {
        val service = BuildState.provider(project)
        val state = service.get()
        val prefix = project.path.removeSuffix(":") + ":"
        prepare(project, state, prefix + PREPARE_TASK)
        // the inner one runs after every afterEvaluate that adds uploads or publications
        project.afterEvaluate {
            afterEvaluate {
                val platforms = extensions.findByType(ModPublishExtension::class.java)?.platforms.orEmpty()
                val afterTag = platforms.filterIsInstance<Github>().map { it.taskName }
                state.tagAfter.addAll((names(this) - afterTag).map { prefix + it })
            }
        }
        project.gradle.taskGraph.whenReady {
            names(project).filter { hasTask(prefix + it) }.forEach { name ->
                val task = project.tasks.getByName(name)
                val path = task.path
                if (task is PublishModTask && GithubRelease.isUnused(state, task)) {
                    task.enabled = false
                    return@forEach
                }
                val upload = when (task) {
                    is PublishModTask -> {
                        val kind = if (task.platform is Github) UploadKind.GITHUB else UploadKind.MOD
                        Upload(path, kind, task.dryRun.get(), null, missingToken(project, task))
                    }
                    is PublishToMavenRepository -> {
                        val url = task.repository?.url
                        Upload(path, UploadKind.MAVEN, false, url, PolyfrostMaven.skipReason(project, url))
                    }
                    else -> Upload(path, UploadKind.LIFECYCLE, false, null)
                }
                state.uploads += upload
                if (task is PublishModTask && upload.skipped != null) {
                    // the preflight's warning doesn't reach uploads that are set up by hand
                    task.onlyIf {
                        it.logger.warn("warning: $path: ${upload.skipped}")
                        false
                    }
                    return@forEach
                }
                task.usesService(service)
                // a live upload in a forced dry run has to fail, not to be skipped
                if (upload.isLive && !Release.flag(project, PublishTargets.DRY_RUN_PROPERTY)) skipPublished(project, task, service)
                // added last, so it only runs once every other action of the task succeeded
                task.doLast { service.get().finishedUploads += path }
            }
        }
    }

    private fun missingToken(project: Project, task: PublishModTask): String? {
        if (task.dryRun.get() || !task.platform.accessToken.orNull.isNullOrEmpty()) return null
        val (platform, property) = when (task.platform) {
            is Modrinth -> "Modrinth" to PublishTargets.MODRINTH_TOKEN
            is Curseforge -> "CurseForge" to PublishTargets.CURSEFORGE_TOKEN
            is Github -> "GitHub" to PublishTargets.GITHUB_TOKEN
            else -> return null
        }
        val login = if (task.platform is Github) " and gh isn't logged in" else ""
        return "$platform is skipped because the Gradle property ${PolyProperties.key(project, property)} is not set$login."
    }

    // the platforms would take the same file twice, or fail a release that is run again to finish it
    private fun skipPublished(project: Project, task: Task, service: Provider<BuildState>) {
        val path = task.path
        fun Task.skip(reason: String) {
            logger.lifecycle("Skipping $path: $reason")
            service.get().finishedUploads += path
            throw StopExecutionException()
        }
        when (task) {
            is PublishModTask -> {
                val version = service.get().releaseVersion?.get() ?: Release.modVersion(project)
                val curseforgeRecord = PublishedUploads.curseforgeRecord(project)
                task.doFirst { PublishedUploads.find(this as PublishModTask, version, curseforgeRecord)?.let { skip(it) } }
                task.doLast { PublishedUploads.record(this as PublishModTask, version, curseforgeRecord) }
            }
            is PublishToMavenRepository -> {
                val url = task.repository?.url ?: return
                val (group, artifact, version) = task.publication?.run { Triple(groupId, artifactId, version) } ?: return
                task.doFirst {
                    if (PublishedUploads.onMaven(url, group, artifact, version)) skip("$group:$artifact:$version is already at $url.")
                }
            }
        }
    }

    // a node that doesn't build has to fail before another one has uploaded anything
    private fun prepare(project: Project, state: BuildState, path: String) {
        val uploads = project.tasks.withType(PublishModTask::class.java)
        val prepare = project.tasks.register(PREPARE_TASK) {
            group = "publishing"
            description = "Builds and checks the files this project uploads. Every upload in the build waits for it."
            dependsOn(
                Callable {
                    project.files(uploads.map { it.platform }.flatMap { listOfNotNull(it.file.takeIf { file -> file.isPresent }, it.additionalFiles) })
                },
            )
        }
        state.prepareTasks += path
        uploads.configureEach {
            dependsOn(prepare)
            mustRunAfter(Callable { state.prepareTasks.toList() })
        }
        project.tasks.withType(PublishToMavenRepository::class.java).configureEach { mustRunAfter(Callable { state.prepareTasks.toList() }) }
    }

    private fun names(project: Project): Set<String> = project.tasks.run {
        withType(PublishModTask::class.java).names + withType(PublishToMavenRepository::class.java).names + names.intersect(LIFECYCLE)
    }
}
