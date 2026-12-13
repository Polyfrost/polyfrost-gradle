package org.polyfrost.gradle

import dev.kikugie.stonecutter.build.StonecutterBuildExtension
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

class PolyfrostModPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        Standalone.rejectStandalone(project, "org.polyfrost.mod")
        val sc = project.extensions.findByType(StonecutterBuildExtension::class.java)
            ?: throw GradleException(
                "org.polyfrost.mod only works on a Stonecutter version node, and ${project.path} is not one. " +
                    "Apply org.polyfrost.mod.settings in settings.gradle.kts and org.polyfrost.mod.root in stonecutter.gradle.kts.",
            )
        val ext = project.extensions.create(EXTENSION, PolyfrostExtension::class.java)
        val ctx = ModContext(project, sc)
        ext.context = ctx
        sc.properties.tags(ctx.mcVersion, ctx.loader.id)
        PolyCheck.registerNode(project)
        Features.all.forEach { it.apply(project, ext, ctx) }
    }

    companion object {
        const val EXTENSION = "polyfrost"
    }
}
