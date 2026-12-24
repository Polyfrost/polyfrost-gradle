package org.polyfrost.gradle.features.api

import me.modmuss50.mpp.ModPublishExtension
import net.fabricmc.loom.task.RemapJarTask
import net.fabricmc.loom.task.RemapSourcesJarTask
import net.fabricmc.loom.util.Constants
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.plugins.MavenPublishPlugin
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.abi.BinariesSource
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.polyfrost.gradle.CheckTier
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.features.loader.LoaderPlatforms
import org.polyfrost.gradle.features.CoreFeature
import org.polyfrost.gradle.features.PublishFeature
import org.polyfrost.gradle.features.publish.PolyfrostMaven
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.rootDirectory

object ApiSetup {
    const val API_JAR = "apiJar"
    const val API_SOURCES_JAR = "apiSourcesJar"
    const val REMAP_API_JAR = "remapApiJar"
    const val REMAP_API_SOURCES_JAR = "remapApiSourcesJar"
    private const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"
    private const val PUBLISH_API = "publishApiPublication"
    private const val EXPLICIT_API = "-Xexplicit-api=strict"
    private const val BUILD_GROUP = "build"

    fun configure(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        if (project.state.executed) {
            throw GradleException(
                "[polyfrost:${ApiRules.LATE_API}] api() was called on ${project.path} after build.gradle.kts finished evaluating, " +
                    "so the loader plugin cannot add the API source set anymore. Call api() directly inside polyfrost { } in build.gradle.kts.",
            )
        }
        val sourceSets = project.extensions.getByType(SourceSetContainer::class.java)
        val main = sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME)
        val api = sourceSets.create(ApiCoordinates.SOURCE_SET)
        wireClasspaths(project, sourceSets, main, api)
        LoaderPlatforms.of(ctx).configureApi(project, ctx, main, api)
        includeInModJars(project, main, api)
        val (classes, sources) = registerJars(project, ctx.modId, LoaderPlatforms.of(ctx).remapsApi(ctx), api)
        registerPublication(project, ext, ctx, classes, sources)
        configureKotlin(project, sourceSets, api)
    }

    fun wireClasspaths(project: Project, sourceSets: SourceSetContainer, main: SourceSet, api: SourceSet) {
        val configurations = project.configurations
        configurations.named(api.compileClasspathConfigurationName) {
            extendsFrom(configurations.getByName(main.compileClasspathConfigurationName))
        }
        configurations.named(api.runtimeClasspathConfigurationName) {
            extendsFrom(configurations.getByName(main.runtimeClasspathConfigurationName))
        }
        val test = sourceSets.getByName(SourceSet.TEST_SOURCE_SET_NAME)
        listOf(main, test).forEach { consumer ->
            consumer.compileClasspath = consumer.compileClasspath.plus(api.output)
            consumer.runtimeClasspath = consumer.runtimeClasspath.plus(api.output)
        }
    }

    private fun includeInModJars(project: Project, main: SourceSet, api: SourceSet) {
        project.tasks.named(main.jarTaskName, Jar::class.java) { from(api.output) }
        project.tasks.named(main.sourcesJarTaskName, Jar::class.java) { from(api.allSource) }
    }

    fun registerJars(
        project: Project,
        modId: String,
        remap: Boolean,
        api: SourceSet,
    ): Pair<TaskProvider<out AbstractArchiveTask>, TaskProvider<out AbstractArchiveTask>> {
        val devLibs = project.layout.buildDirectory.dir("devlibs")
        val license = CoreFeature.licenseFile(project)
        val apiJar = project.tasks.register(API_JAR, Jar::class.java) {
            group = BUILD_GROUP
            description = "Builds a jar with only the API classes from src/api."
            archiveClassifier.set(if (remap) "api-dev" else "api")
            if (remap) {
                destinationDirectory.set(devLibs)
                // without a fabric.mod.json, Loom only remaps the jar for the mods that use it when it says so
                manifest.attributes(mapOf(Constants.Manifest.REMAP_KEY to "true"))
            }
            from(api.output)
            from(license) { rename { "${it}_$modId" } }
        }
        val apiSourcesJar = project.tasks.register(API_SOURCES_JAR, Jar::class.java) {
            group = BUILD_GROUP
            description = "Builds a jar with only the API sources from src/api."
            archiveClassifier.set(if (remap) "api-dev-sources" else "api-sources")
            if (remap) destinationDirectory.set(devLibs)
            CoreFeature.onlySources(this)
            from(api.allSource)
            from(license) { rename { "${it}_$modId" } }
        }
        if (!remap) {
            finishJars(project, apiJar, apiSourcesJar)
            return apiJar to apiSourcesJar
        }
        val apiClasspath = project.configurations.named(api.compileClasspathConfigurationName)
        val remapApiJar = project.tasks.register(REMAP_API_JAR, RemapJarTask::class.java) {
            group = BUILD_GROUP
            description = "Remaps the API jar to intermediary names, for mods that compile against this API."
            inputFile.set(apiJar.flatMap { it.archiveFile })
            classpath.from(apiClasspath)
            addNestedDependencies.set(false)
            archiveClassifier.set("api")
        }
        val remapApiSourcesJar = project.tasks.register(REMAP_API_SOURCES_JAR, RemapSourcesJarTask::class.java) {
            group = BUILD_GROUP
            description = "Remaps the API sources jar to intermediary names."
            inputFile.set(apiSourcesJar.flatMap { it.archiveFile })
            classpath.from(apiClasspath)
            archiveClassifier.set("api-sources")
        }
        finishJars(project, remapApiJar, remapApiSourcesJar)
        return remapApiJar to remapApiSourcesJar
    }

    private fun finishJars(project: Project, vararg jars: TaskProvider<out Task>) {
        project.tasks.named("assemble") { dependsOn(*jars) }
    }

    private fun registerPublication(
        project: Project,
        ext: PolyfrostExtension,
        ctx: ModContext,
        classes: TaskProvider<out AbstractArchiveTask>,
        sources: TaskProvider<out AbstractArchiveTask>,
    ) {
        project.pluginManager.apply(MavenPublishPlugin::class.java)
        val publishing = project.extensions.getByType(PublishingExtension::class.java)
        val publication = publishing.publications.register(ApiCoordinates.PUBLICATION, MavenPublication::class.java) {
            groupId = ctx.modGroup
            artifactId = ApiCoordinates.apiArtifactId(ctx.modId, ctx.mcVersion, ctx.loader.id)
            version = ctx.buildVersion
            artifact(classes) { classifier = null }
            artifact(sources) { classifier = "sources" }
        }
        project.afterEvaluate {
            val forceDryRun = Release.flag(project, PublishTargets.DRY_RUN_PROPERTY)
            // a missing project ID makes only the mod's uploads a dry run, and then the API must not go out alone
            if (forceDryRun || !extensions.getByType(ModPublishExtension::class.java).dryRun.get()) publishWithMod(project)
            val targets = PublishFeature.configureMavenRepositories(project, ext, forceDryRun)
            val target = targets.first().second
            if (!target.dryRun || ext.publishing.maven.get()) return@afterEvaluate
            val localUrls = targets.joinToString { it.second.url.toString() }
            val properties = PolyProperties.of(project)
            val realUrls = targets.joinToString { (name, _) -> PolyfrostMaven.url(properties, name.takeUnless { it == PolyfrostMaven.REPOSITORY }) ?: "an unset Maven URL" }
            project.tasks.withType(PublishToMavenRepository::class.java).configureEach {
                val task = this
                if (task.name.startsWith(PUBLISH_API)) {
                    doFirst { task.logger.lifecycle("Maven dry run (${target.reason}): ${task.path} publishes to $localUrls instead of $realUrls.") }
                }
            }
        }
    }

    /**
     * Makes `publishMods` publish the API too, so a release can't forget it.
     */
    fun publishWithMod(project: Project) {
        val uploads = project.tasks.withType(PublishToMavenRepository::class.java).matching { it.name.startsWith(PUBLISH_API) }
        project.tasks.named(PublishFeature.PUBLISH_MODS) { dependsOn(uploads) }
    }

    @OptIn(ExperimentalAbiValidation::class)
    fun configureKotlin(project: Project, sourceSets: SourceSetContainer, api: SourceSet) {
        val root = project.rootDirectory
        project.pluginManager.withPlugin(KOTLIN_JVM) {
            val kotlin = project.extensions.getByType(KotlinJvmProjectExtension::class.java)
            val compilations = kotlin.target.compilations
            // kotlin.explicitApi() only covers main
            compilations.getByName(api.name).compileTaskProvider.configure { compilerOptions.freeCompilerArgs.add(EXPLICIT_API) }
            // lets the mod set internal hooks of its API. associateWith would put the API on its own classpath, which extends main's
            listOf(SourceSet.MAIN_SOURCE_SET_NAME, SourceSet.TEST_SOURCE_SET_NAME).forEach { name ->
                project.tasks.named(compilations.getByName(name).compileKotlinTaskName, KotlinJvmCompile::class.java) { friendPaths.from(api.output.classesDirs) }
            }
            // unlike project.provider, this is read after the compile tasks even when the configuration cache stores it
            val included = api.output.classesDirs.elements.map { dirs -> AbiClassNames.of(dirs.map { it.asFile }) }
            kotlin.abiValidation {
                binariesSource.set(BinariesSource.NON_TEST_COMPILATIONS)
                referenceDumpDir.set(root.dir(ApiCoordinates.ABI_DIR))
                filters.include.byNames.set(included)
                filters.exclude.byNames.set(included.map(AbiClassNames::exclusions))
                PolyCheck.check(project, checkTaskProvider, CheckTier.NODE)
            }
        }
        project.afterEvaluate {
            if (!pluginManager.hasPlugin(KOTLIN_JVM)) {
                logger.warn(
                    "warning: [polyfrost:${ApiRules.ABI_NEEDS_KOTLIN}] $path has an API but no Kotlin JVM plugin, so its binary compatibility is not checked. " +
                        "Add kotlin(\"jvm\") to the plugins {} block of build.gradle.kts.",
                )
            }
        }
    }
}
