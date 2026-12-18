package org.polyfrost.gradle.features.beta

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.ReleaseProblem

object BetaBuild {
    const val PROPERTY = "polyfrost.beta"
    const val ENV_SUFFIX = "BETA"
    const val SUFFIX = "-beta"
    const val RULE = "release.beta-build"
    const val GENERATE_TASK = "generateBuildInfo"

    fun enabled(property: String?, env: String?): Boolean =
        (property ?: env)?.trim()?.equals("true", ignoreCase = true) == true

    fun enabled(project: Project): Boolean {
        val properties = PolyProperties.of(project)
        return enabled(properties[PROPERTY], properties.env(ENV_SUFFIX))
    }

    fun version(modVersion: String, beta: Boolean): String = if (beta) "$modVersion$SUFFIX" else modVersion

    fun resourcePath(modId: String): String = "$modId-build.properties"

    fun properties(beta: Boolean, version: String): String = "beta=$beta\nversion=$version\n"

    fun releaseProblem(version: String, properties: PolyProperties): ReleaseProblem {
        val beta = properties.key(PROPERTY)
        val env = properties.envName(ENV_SUFFIX)
        return ReleaseProblem(
            RULE,
            "This is a beta build of $version (-P$beta or $env is true), and beta builds are only for testers.",
            "Build without -P$beta and $env to release, or add -P${properties.key(PublishTargets.DRY_RUN_PROPERTY)} to check the release.",
        )
    }
}

@CacheableTask
abstract class GenerateBuildInfo : DefaultTask() {
    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val beta: Property<Boolean>

    @get:Input
    abstract val version: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        File(dir, BetaBuild.resourcePath(modId.get())).apply { parentFile.mkdirs() }
            .writeText(BetaBuild.properties(beta.get(), version.get()), Charsets.UTF_8)
    }
}
