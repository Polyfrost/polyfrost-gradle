package org.polyfrost.gradle.features.publish

import java.io.Serializable
import java.net.URI
import java.util.concurrent.Callable
import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.PublishModTask
import me.modmuss50.mpp.platforms.github.Github
import org.gradle.api.Project
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.polyfrost.gradle.BuildState

enum class UploadKind { MOD, GITHUB, MAVEN, LIFECYCLE }

data class Upload(val path: String, val kind: UploadKind, val dryRun: Boolean, val url: URI?) : Serializable {
    val isMod: Boolean get() = kind == UploadKind.MOD || kind == UploadKind.GITHUB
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
                state.uploads += when (task) {
                    is PublishModTask -> Upload(path, if (task.platform is Github) UploadKind.GITHUB else UploadKind.MOD, task.dryRun.get(), null)
                    is PublishToMavenRepository -> Upload(path, UploadKind.MAVEN, false, task.repository?.url)
                    else -> Upload(path, UploadKind.LIFECYCLE, false, null)
                }
                task.usesService(service)
                // added last, so it only runs once every other action of the task succeeded
                task.doLast { service.get().finishedUploads += path }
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
