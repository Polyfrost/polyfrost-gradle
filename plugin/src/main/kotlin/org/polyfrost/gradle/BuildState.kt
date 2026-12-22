package org.polyfrost.gradle

import java.util.concurrent.ConcurrentHashMap
import org.gradle.api.Project
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

// isolated projects forbid reading another project's plugins, extensions and tasks, so the root project's plugins
// leave here what the other projects need; Gradle always configures the root project before the others
abstract class BuildState : BuildService<BuildServiceParameters.None> {
    // the settings plugin gates every project's uploads, so a release without it would miss some
    @Volatile
    var settingsPlugin: Boolean = false

    val rootPlugins: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile
    var rootRatchetFrom: Provider<String>? = null

    // subprojects whose polyCheckNode and polyFixNode the root's polyCheck and polyFix run
    val checkedProjects: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // Stonecutter nodes that write a report for the root's unused import check
    val unusedImportNodes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    val warnings: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // the problem and SARIF files of the checks in this build's task graph, the only ones polyCheckReport reads
    val checkReports: MutableSet<RegularFile> = ConcurrentHashMap.newKeySet()

    companion object {
        fun of(project: Project): BuildState =
            project.gradle.sharedServices.registerIfAbsent("polyfrostBuildState", BuildState::class.java) {}.get()
    }
}
