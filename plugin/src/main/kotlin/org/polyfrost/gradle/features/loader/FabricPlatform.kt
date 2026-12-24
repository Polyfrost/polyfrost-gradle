package org.polyfrost.gradle.features.loader

import dev.kikugie.loomx.LoomCompatDependencyExtension
import dev.kikugie.loomx.LoomCompatProjectExtension
import net.fabricmc.loom.api.LoomGradleExtensionAPI
import net.ornithemc.ploceus.api.PloceusGradleExtensionApi
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.language.jvm.tasks.ProcessResources
import org.polyfrost.gradle.FeatherOverrides
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.PolyfrostSettingsPlugin
import org.polyfrost.gradle.features.loader.ForgeLike.KOTLIN_JVM
import org.polyfrost.gradle.rootBuildDirectory

object FabricPlatform : LoaderPlatform {
    private const val LOOM_REMAP = "net.fabricmc.fabric-loom-remap"
    private const val PLOCEUS = "ploceus"

    override val compileOnlyModsConfiguration: String = "modCompileOnly"

    override val localRuntimeModsConfiguration: String = "modLocalRuntime"

    override fun remapsApi(ctx: ModContext): Boolean = !ctx.isUnobfuscated

    override fun modJar(project: Project): Provider<out AbstractArchiveTask> =
        project.extensions.getByType(LoomCompatProjectExtension::class.java).modJar

    override fun modSourcesJar(project: Project): Provider<out AbstractArchiveTask> =
        project.extensions.getByType(LoomCompatProjectExtension::class.java).modSourcesJar

    override fun configureApi(project: Project, ctx: ModContext, main: SourceSet, api: SourceSet) {
        val loom = project.extensions.getByType(LoomGradleExtensionAPI::class.java)
        if (remapsApi(ctx)) loom.createRemapConfigurations(api)
        loom.mods.maybeCreate(ctx.modId).apply {
            sourceSet(main)
            sourceSet(api)
        }
    }

    override fun applyPlugins(project: Project, ctx: ModContext) {
        project.pluginManager.apply(PolyfrostSettingsPlugin.LOOM_BACK_COMPAT)
        if (!ctx.isOrnithe) return
        project.pluginManager.apply(LOOM_REMAP)
        project.pluginManager.apply(PLOCEUS)
        project.configurations.configureEach { exclude(mapOf("group" to "org.lwjgl.lwjgl")) }
        project.extensions.getByType(PloceusGradleExtensionApi::class.java).setIntermediaryGeneration(2)
    }

    override fun configure(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        configureDependencies(project, ext, ctx)
        configureLoom(project, ext, ctx)
        configureResources(project, ext, ctx)
        registerBuildAndCollect(project, ctx)
    }

    private fun configureDependencies(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val deps = project.dependencies
        val loaderVersion = ctx.requireProp("deps.fabric_loader")
        deps.add("minecraft", "com.mojang:minecraft:${ctx.prop("deps.minecraft") ?: ctx.mcVersion}")

        if (ctx.isOrnithe) {
            val ploceus = project.extensions.getByType(PloceusGradleExtensionApi::class.java)
            val featherBuild = ctx.requireProp("deps.feather_build", "feather_build")
            val overrides = FeatherOverrides.file(project)
            val mappings = ploceus.layeredMappings {
                mappings("net.ornithemc:feather-gen2:${ctx.mcVersion}+build.$featherBuild:v2") { containsUnpick() }
                mappings(overrides)
            }
            deps.add("mappings", mappings)
            ctx.localProp("deps.osl", "deps.osl_version")?.let(ploceus::dependOsl)
            // the game's LWJGL 2 is excluded, so compiling and the dev run need Pylon even without OneConfig
            val pylon = "pl.tomgirl:pylon:${ctx.requireProp("deps.pylon")}"
            deps.add("modCompileOnly", pylon)
            deps.add("modLocalRuntime", pylon)
        } else {
            deps.extensions.getByType(LoomCompatDependencyExtension::class.java).applyMojangMappings()
        }

        deps.add("modImplementation", "net.fabricmc:fabric-loader:$loaderVersion")
        project.pluginManager.withPlugin(KOTLIN_JVM) {
            val languageKotlin = "net.fabricmc:fabric-language-kotlin:${ctx.requireProp("deps.fabric_language_kotlin")}"
            deps.add("modLocalRuntime", languageKotlin)
            // only the remapping Loom passes modLocalRuntime on to tests, and Fabric Loader won't start a mod whose dependency is missing
            if (ctx.isUnobfuscated) deps.add("testRuntimeOnly", languageKotlin)
        }
        addLater(project, "modImplementation") {
            if (!ext.oneconfigEnabled.get()) return@addLater emptyList()
            listOf(deps.create("org.polyfrost.oneconfig:${ctx.mcVersion}-${ctx.loader.id}:${ctx.requireProp("deps.oneconfig")}"))
        }
        addLater(project, "implementation") {
            if (!ext.oneconfigEnabled.get()) return@addLater emptyList()
            val version = ctx.requireProp("deps.oneconfig")
            ext.oneconfigModules.get().distinct().map { deps.create("org.polyfrost.oneconfig:$it:$version") }
        }
        addLater(project, "modImplementation") {
            if (ctx.isOrnithe || !ext.fabricApi.get()) return@addLater emptyList()
            listOf(deps.create("net.fabricmc.fabric-api:fabric-api:${ctx.requireProp("deps.fabric_api")}"))
        }
    }

    private fun addLater(project: Project, configuration: String, dependencies: () -> List<Dependency>) {
        project.configurations.named(configuration) {
            this.dependencies.addAllLater(project.provider(dependencies))
        }
    }

    private fun configureLoom(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val loom = project.extensions.getByType(LoomGradleExtensionAPI::class.java)
        val root = project.rootDir
        // stored entries compress better as a whole, inside the mod jar
        loom.uncompressNestedJars.convention(true)
        loom.fabricModJsonPath.set(root.resolve("src/main/resources/fabric.mod.json"))
        val classTweaker = ext.classTweakerName().map { root.resolve("src/main/resources/$it") }
        loom.accessWidenerPath.set(
            project.layout.file(classTweaker.map { file -> if (file.exists()) ctx.sc.process(file, PROCESSED_CLASS_TWEAKER) else null }),
        )

        loom.decompilerOptions.named("vineflower") {
            options.put("mark-corresponding-synthetics", "1")
        }

        val mac = project.providers.systemProperty("os.name").getOrElse("").startsWith("Mac")
        val autoWorld = project.providers.gradleProperty("autoWorld").orNull
        loom.runConfigs.configureEach {
            preferGradleTask.set(true)
            generateRunConfig.set(true)
            runDirectory.set(root.resolve(if (ctx.isOrnithe) "run/${ctx.loader.id}" else "run"))
            jvmArguments.add("-Dmixin.debug.export=true")
            if (ctx.isOrnithe && mac) jvmArguments.add("-XstartOnFirstThread")
            if (autoWorld != null) programArguments.addAll("--quickPlaySingleplayer", autoWorld)
        }
        loom.runConfigs.findByName("server")?.let(loom.runConfigs::remove)
    }

    private fun configureResources(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val props = mapOf(
            "mod_id" to ctx.modId,
            "mod_name" to ctx.modName,
            "mod_version" to ctx.buildVersion,
            "mod_description" to ctx.modDescription,
            "java_version" to ctx.requiredJava.majorVersion,
            "oneconfig_version" to ctx.prop("deps.oneconfig").orEmpty(),
            "minecraft_version_range" to ctx.requireProp("mod.mc_compat"),
            "loader_version" to ctx.requireProp("deps.fabric_loader"),
        )
        val extra = ext.modJson.properties
        project.tasks.named("processResources", ProcessResources::class.java) {
            inputs.properties(props)
            inputs.property("polyfrostModJsonProperties", extra)
            filesMatching("fabric.mod.json") { expand(props + extra.get()) }
            exclude(ModsToml.NEOFORGE_FILE, ModsToml.FORGE_FILE, AccessTransformers.PATH)
        }
    }

    private fun registerBuildAndCollect(project: Project, ctx: ModContext) {
        val loomx = project.extensions.getByType(LoomCompatProjectExtension::class.java)
        project.tasks.register("buildAndCollect", Copy::class.java) {
            group = "build"
            description = "Builds the mod jar and sources jar and copies them to build/libs/<mod version>/ in the root project."
            inputs.property("version", ctx.modVersion)
            from(loomx.modJar.flatMap { it.archiveFile }, loomx.modSourcesJar.flatMap { it.archiveFile })
            into(project.rootBuildDirectory.dir("libs/${ctx.modVersion}"))
        }
    }
}
