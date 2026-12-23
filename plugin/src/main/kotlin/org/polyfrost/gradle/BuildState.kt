package org.polyfrost.gradle

import java.util.concurrent.ConcurrentHashMap
import org.gradle.api.Project
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.polyfrost.gradle.features.publish.GithubParent
import org.polyfrost.gradle.features.publish.Upload

// isolated projects forbid reading another project's plugins, extensions and tasks, so the root project's plugins
// leave here what the other projects need; Gradle always configures the root project before the others
abstract class BuildState : BuildService<BuildServiceParameters.None> {
    // the settings plugin gates every project's uploads, so a release without it would miss some
    @Volatile
    var settingsPlugin: Boolean = false

    val rootPlugins: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile
    var rootRatchetFrom: Provider<String>? = null

    @Volatile
    var rootModId: Provider<String>? = null

    // the version org.polyfrost.release releases
    @Volatile
    var releaseVersion: Provider<String>? = null

    // the projects org.polyfrost.release.project wires, and the ones a Stonecutter controller owns
    val releaseProjects: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val releaseNodes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // subprojects whose polyCheckNode and polyFixNode the root's polyCheck and polyFix run
    val checkedProjects: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // Stonecutter nodes that write a report for the root's unused import check
    val unusedImportNodes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    val warnings: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // the problem and SARIF files of the checks in this build's task graph, the only ones polyCheckReport reads
    val checkReports: MutableSet<RegularFile> = ConcurrentHashMap.newKeySet()

    // the release that every other project's GitHub upload joins, unless GitHub is off
    @Volatile
    var githubParent: GithubParent? = null

    // whether any project uploads with publishing { loader }
    @Volatile
    var managedUploads: Boolean = false

    // the tasks that build and check what each project uploads, by path
    val prepareTasks: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // the publish tasks tagRelease runs after, by path
    val tagAfter: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // the publish tasks in this build's task graph
    val uploads: MutableSet<Upload> = ConcurrentHashMap.newKeySet()

    // the publish tasks that succeeded, by path; filled while tasks run, so it is never read from the configuration cache
    val finishedUploads: MutableSet<String> = ConcurrentHashMap.newKeySet()

    companion object {
        fun provider(project: Project): Provider<BuildState> =
            project.gradle.sharedServices.registerIfAbsent("polyfrostBuildState", BuildState::class.java) {}

        fun of(project: Project): BuildState = provider(project).get()
    }
}
