package org.polyfrost.gradle.features.loader

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import net.neoforged.moddevgradle.legacyforge.dsl.LegacyForgeExtension
import net.neoforged.moddevgradle.legacyforge.dsl.MixinExtension
import org.gradle.api.Project
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.process.CommandLineArgumentProvider
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyfrostExtension

object LegacyForgePlatform : LoaderPlatform {
    const val PLUGIN = "net.neoforged.moddev.legacyforge"
    const val REOBF_JAR = "reobfJar"
    const val GENERATE_SRG_AT = "generateSrgAccessTransformer"
    private const val CLIENT_RUN = "client"
    private const val MIXIN_KEY = "deps.mixin"
    private const val MIXIN_EXTRAS_KEY = "deps.mixinextras"
    private const val MCP_CONFIG_KEY = "deps.mcp_config"
    private const val MIXIN_CONFIGS = "MixinConfigs"
    private const val ERROR_PRONE = "errorprone"
    private const val NO_PROCESSING_LINT = "-Xlint:-processing"
    private const val ERROR_PRONE_FIRST = "polyfrostErrorProneFirst"

    override val compileOnlyModsConfiguration: String = "modCompileOnly"

    override val localRuntimeModsConfiguration: String = "modRuntimeOnly"

    override val implementationModsConfiguration: String = "modImplementation"

    fun refmap(ctx: ModContext): String = "${ctx.modId}.refmap.json"

    override fun applyPlugins(project: Project, ctx: ModContext) {
        ForgeLike.applyJava(project)
        project.pluginManager.apply(PLUGIN)
    }

    override fun configure(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val legacy = project.extensions.getByType(LegacyForgeExtension::class.java)
        val main = project.extensions.getByType(SourceSetContainer::class.java).getByName(SourceSet.MAIN_SOURCE_SET_NAME)
        val namedAccessTransformer = ForgeLike.accessTransformer(project, ctx)
        val autoWorld = project.providers.gradleProperty("autoWorld").orNull
        val mixinConfigs = ForgeLike.mixinConfigs(project, ext, ctx)

        legacy.setVersion("${ForgeLike.minecraftVersion(ctx)}-${ForgeLike.loaderVersionOf(ctx)}")
        val accessTransformer = namedAccessTransformer?.let { registerSrgAccessTransformer(project, ctx, it) }
        if (accessTransformer != null) legacy.accessTransformers.from(accessTransformer.flatMap { it.output })
        legacy.validateAccessTransformers.set(true)
        legacy.runs.register(CLIENT_RUN) {
            client()
            gameDirectory.set(ForgeLike.runDirectory(project, ctx))
            systemProperty("mixin.debug.export", "true")
            if (autoWorld != null) programArguments.addAll("--quickPlaySingleplayer", autoWorld)
        }
        legacy.mods.register(ctx.modId) { sourceSet(main) }

        val mixin = project.extensions.getByType(MixinExtension::class.java)
        mixin.add(main, refmap(ctx))
        mixin.configs.addAll(mixinConfigs)
        addMixinDependencies(project, ctx)
        project.tasks.named(main.compileJavaTaskName, JavaCompile::class.java) {
            options.compilerArgumentProviders.add(CommandLineArgumentProvider { listOf(NO_PROCESSING_LINT) })
            val errorProne = project.configurations.findByName(ERROR_PRONE) ?: return@named
            val first = project.configurations.maybeCreate(ERROR_PRONE_FIRST).apply {
                isCanBeConsumed = false
                isCanBeResolved = true
                description = "Error Prone ahead of the Mixin processor, whose jar bundles an old Guava."
                extendsFrom(errorProne)
            }
            options.annotationProcessorPath = project.files(first, main.annotationProcessorPath)
        }
        configureMixinConfigs(project, ctx, mixinConfigs)
        configureManifest(project, mixinConfigs)

        ForgeLike.configure(project, ext, ctx, this, namedAccessTransformer, accessTransformer?.flatMap { it.output })
    }

    private fun registerSrgAccessTransformer(project: Project, ctx: ModContext, named: Provider<RegularFile>) =
        project.tasks.register(GENERATE_SRG_AT, GenerateSrgAccessTransformer::class.java) {
            group = "build"
            description = "Turns the access transformer made from ${ctx.modId}.ct into SRG names, which Forge ${ctx.mcVersion} reads."
            input.set(named)
            minecraftVersion.set(ForgeLike.minecraftVersion(ctx))
            mcpConfig.from(
                project.configurations.detachedConfiguration(
                    project.dependencies.create("de.oceanlabs.mcp:mcp_config:${ctx.requireProp(MCP_CONFIG_KEY)}@zip"),
                ),
            )
            mojangMappings.set(
                project.gradle.gradleUserHomeDir.resolve("caches/polyfrost/mojang/${ForgeLike.minecraftVersion(ctx)}/client.txt"),
            )
            output.set(project.layout.buildDirectory.file("generated/polyfrost/srgAccessTransformer/${AccessTransformers.PATH}"))
        }

    private fun addMixinDependencies(project: Project, ctx: ModContext) {
        val deps = project.dependencies
        val mixinExtras = ctx.requireProp(MIXIN_EXTRAS_KEY)
        deps.add("annotationProcessor", "org.spongepowered:mixin:${ctx.requireProp(MIXIN_KEY)}:processor")
        deps.add("annotationProcessor", "io.github.llamalad7:mixinextras-common:$mixinExtras")
        deps.add("compileOnly", "io.github.llamalad7:mixinextras-common:$mixinExtras")
        deps.add("implementation", "io.github.llamalad7:mixinextras-forge:$mixinExtras")
        deps.add("jarJar", "io.github.llamalad7:mixinextras-forge:$mixinExtras")
    }

    private fun configureMixinConfigs(project: Project, ctx: ModContext, configs: Provider<List<String>>) {
        val refmap = refmap(ctx)
        project.tasks.named("processResources", ProcessResources::class.java) {
            inputs.property("polyfrostMixinConfigs", configs)
            inputs.property("polyfrostRefmap", refmap)
            doLast {
                val out = (this as ProcessResources).destinationDir
                configs.get().map(out::resolve).filter(File::isFile).forEach { file ->
                    val updated = MixinRefmaps.withRefmap(file.readText(Charsets.UTF_8), refmap)
                    if (updated != null) file.writeText(updated, Charsets.UTF_8)
                }
            }
        }
    }

    private fun configureManifest(project: Project, configs: Provider<List<String>>) {
        project.tasks.withType(Jar::class.java).matching { it.name == "jar" || it.name == REOBF_JAR }.configureEach {
            inputs.property("polyfrostMixinConfigs", configs)
            doFirst {
                val names = configs.get()
                if (names.isNotEmpty()) manifest.attributes(mapOf(MIXIN_CONFIGS to names.joinToString(",")))
            }
        }
    }

    override fun modJar(project: Project): Provider<out AbstractArchiveTask> = project.tasks.named(REOBF_JAR, AbstractArchiveTask::class.java)

    override fun modSourcesJar(project: Project): Provider<out AbstractArchiveTask> = project.tasks.named("sourcesJar", Jar::class.java)

    override fun configureApi(project: Project, ctx: ModContext, main: SourceSet, api: SourceSet) {
        project.extensions.getByType(LegacyForgeExtension::class.java).mods.named(ctx.modId) { sourceSet(api) }
    }
}

object MixinRefmaps {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun withRefmap(json: String, refmap: String): String? {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull() as? JsonObject ?: return null
        if (root.has("refmap")) return null
        root.addProperty("refmap", refmap)
        return gson.toJson(root) + "\n"
    }
}
