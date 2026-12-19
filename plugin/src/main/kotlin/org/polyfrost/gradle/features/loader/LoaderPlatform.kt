package org.polyfrost.gradle.features.loader

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.PolyfrostExtension

// outside build/, so a clean doesn't invalidate the configuration cache that reads it
const val PROCESSED_CLASS_TWEAKER = ".gradle/polyfrost/processed.ct"

interface LoaderPlatform {
    val compileOnlyModsConfiguration: String

    val localRuntimeModsConfiguration: String

    val implementationModsConfiguration: String get() = "implementation"

    fun remapsApi(ctx: ModContext): Boolean = false

    fun applyPlugins(project: Project, ctx: ModContext)

    fun configure(project: Project, ext: PolyfrostExtension, ctx: ModContext)

    fun modJar(project: Project): Provider<out AbstractArchiveTask>

    fun modSourcesJar(project: Project): Provider<out AbstractArchiveTask>

    fun configureApi(project: Project, ctx: ModContext, main: SourceSet, api: SourceSet) {}
}

object LoaderPlatforms {
    fun of(ctx: ModContext): LoaderPlatform = when (ctx.loader) {
        ModLoader.FABRIC, ModLoader.ORNITHE -> FabricPlatform
        ModLoader.NEOFORGE -> NeoForgePlatform
        ModLoader.FORGE -> LegacyForgePlatform
    }
}
