package org.polyfrost.gradle

import dev.kikugie.stonecutter.controller.StonecutterControllerExtension
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

class PolyfrostRootPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        if (project != project.rootProject) {
            throw GradleException(
                "org.polyfrost.mod.root belongs in stonecutter.gradle.kts of the root project, not ${project.path}. " +
                    "Use org.polyfrost.mod in build.gradle.kts instead.",
            )
        }
        Standalone.rejectStandalone(project, "org.polyfrost.mod.root")
        project.pluginManager.apply(PolyfrostSettingsPlugin.STONECUTTER)
        val controller = project.extensions.findByType(StonecutterControllerExtension::class.java)
            ?: throw GradleException(
                "Stonecutter is not set up for ${project.rootProject.name}. " +
                    "Apply id(\"org.polyfrost.mod.settings\") in settings.gradle.kts first.",
            )
        val ext = project.extensions.create(EXTENSION, PolyfrostRootExtension::class.java)
        BuildState.of(project).apply {
            rootPlugins.add(ID)
            rootRatchetFrom = ext.format.ratchetFrom
        }
        PolyCheck.registerRoot(
            project,
            project.provider { controller.versions.map { it.project } },
            project.provider { controller.active?.project },
        )
        Features.all.forEach { it.applyRoot(project, ext) }
    }

    companion object {
        const val ID = "org.polyfrost.mod.root"
        const val EXTENSION = "polyfrost"
    }
}
