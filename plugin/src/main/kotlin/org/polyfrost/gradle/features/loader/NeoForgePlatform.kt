package org.polyfrost.gradle.features.loader

import net.neoforged.moddevgradle.dsl.NeoForgeExtension
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.jvm.tasks.Jar
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyfrostExtension

object NeoForgePlatform : LoaderPlatform {
    const val PLUGIN = "net.neoforged.moddev"
    private const val CLIENT_RUN = "client"

    override val compileOnlyModsConfiguration: String = "compileOnly"

    override val localRuntimeModsConfiguration: String = ForgeLike.LOCAL_RUNTIME

    override fun applyPlugins(project: Project, ctx: ModContext) {
        ForgeLike.applyJava(project)
        project.pluginManager.apply(PLUGIN)
        ForgeLike.createLocalRuntime(project)
    }

    override fun configure(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val neoForge = project.extensions.getByType(NeoForgeExtension::class.java)
        val main = project.extensions.getByType(SourceSetContainer::class.java).getByName(SourceSet.MAIN_SOURCE_SET_NAME)
        val accessTransformer = ForgeLike.accessTransformer(project, ctx)
        val autoWorld = project.providers.gradleProperty("autoWorld").orNull

        neoForge.setVersion(ForgeLike.loaderVersionOf(ctx))
        if (accessTransformer != null) neoForge.accessTransformers.from(accessTransformer)
        neoForge.runs.register(CLIENT_RUN) {
            client()
            gameDirectory.set(ForgeLike.runDirectory(project, ctx))
            systemProperty("mixin.debug.export", "true")
            if (autoWorld != null) programArguments.addAll("--quickPlaySingleplayer", autoWorld)
        }
        neoForge.mods.register(ctx.modId) { sourceSet(main) }

        ForgeLike.configure(project, ext, ctx, this, accessTransformer)
    }

    override fun modJar(project: Project): Provider<out AbstractArchiveTask> = project.tasks.named("jar", Jar::class.java)

    override fun modSourcesJar(project: Project): Provider<out AbstractArchiveTask> = project.tasks.named("sourcesJar", Jar::class.java)

    override fun configureApi(project: Project, ctx: ModContext, main: SourceSet, api: SourceSet) {
        project.extensions.getByType(NeoForgeExtension::class.java).mods.named(ctx.modId) { sourceSet(api) }
    }
}
