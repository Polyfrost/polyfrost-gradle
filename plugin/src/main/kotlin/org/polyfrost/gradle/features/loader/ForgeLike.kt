package org.polyfrost.gradle.features.loader

import com.google.gson.JsonObject
import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.plugins.JavaLibraryPlugin
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.features.validation.LoaderEntries
import org.polyfrost.gradle.features.validation.ModJsonTransform
import org.polyfrost.gradle.rootBuildDirectory

object ForgeLike {
    const val LOCAL_RUNTIME = "localRuntime"
    const val GENERATE_MODS_TOML = "generateModsToml"
    const val GENERATE_AT = "generateAccessTransformer"
    const val KFF_RULE = "loader.kotlin-for-forge"
    const val AT_RULE = "loader.access-transformer"
    const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"
    const val KFF_KEY = "deps.kotlinforforge"
    private const val MOD_JSON = "fabric.mod.json"
    private const val PROCESSED_CLASS_TWEAKER = "build/processed.ct"
    private const val PACK_FORMAT_KEY = "mod.pack_format"
    private const val PACK_MCMETA = "pack.mcmeta"

    fun applyJava(project: Project) {
        project.pluginManager.apply(JavaLibraryPlugin::class.java)
    }

    fun createLocalRuntime(project: Project) {
        val local = project.configurations.maybeCreate(LOCAL_RUNTIME)
        local.isCanBeConsumed = false
        local.isCanBeResolved = false
        project.configurations.named("runtimeClasspath") { extendsFrom(local) }
    }

    fun loaderVersionOf(ctx: ModContext): String =
        ctx.requireProp(if (ctx.loader == ModLoader.FORGE) "deps.forge" else "deps.neoforge")

    fun minecraftVersion(ctx: ModContext): String = ctx.prop("deps.minecraft") ?: ctx.mcVersion

    fun runDirectory(project: Project, ctx: ModContext): File = project.rootDir.resolve("run/${ctx.loader.id}")

    fun kotlinForForgeModule(loader: ModLoader): String =
        if (loader == ModLoader.FORGE) "thedarkcolour:kotlinforforge" else "thedarkcolour:kotlinforforge-neoforge"

    fun accessTransformer(project: Project, ctx: ModContext): Provider<RegularFile>? {
        val tweaker = project.rootDir.resolve("src/main/resources/${ctx.modId}.ct")
        if (!tweaker.isFile) return null
        val text = ctx.sc.process(tweaker, PROCESSED_CLASS_TWEAKER).readText(Charsets.UTF_8)
        val skipped = AccessTransformers.unsupported(text)
        if (skipped.isNotEmpty()) {
            project.logger.warn(
                "warning: [polyfrost:$AT_RULE] ${ctx.nodeName} cannot turn these ${ctx.modId}.ct entries into access transformer lines, " +
                    "so ${ctx.loader.displayName} ignores them:\n" + skipped.joinToString("\n") { "  $it" } +
                    "\nUse a mixin or an accessor for them, or wrap them in a Stonecutter condition that leaves out ${ctx.loader.id}.",
            )
        }
        val converted = AccessTransformers.fromClassTweaker(text)
        if (converted.isEmpty()) return null
        return project.tasks.register(GENERATE_AT, WriteAccessTransformer::class.java) {
            group = "build"
            description = "Writes the access transformer made from ${ctx.modId}.ct."
            this.text.set(converted)
            output.set(project.layout.buildDirectory.file("generated/polyfrost/accessTransformer/${AccessTransformers.PATH}"))
        }.flatMap { it.output }
    }

    fun configure(
        project: Project,
        ext: PolyfrostExtension,
        ctx: ModContext,
        platform: LoaderPlatform,
        accessTransformer: Provider<RegularFile>?,
        packagedAccessTransformer: Provider<RegularFile>? = accessTransformer,
    ) {
        rejectClassTweakerName(project, ext, ctx)
        addKotlinForForge(project, ctx, platform)
        addDependencies(project, ext, ctx)
        val modsToml = registerModsToml(project, ext, ctx, accessTransformer != null)
        configureResources(project, ext, ctx, modsToml, packagedAccessTransformer)
        configureJar(project, ctx)
        registerBuildAndCollect(project, ctx, platform)
    }

    fun mixinConfigs(project: Project, ext: PolyfrostExtension, ctx: ModContext): Provider<List<String>> = project.provider {
        preparedModJson(project, ext, ctx)?.let(ModsToml::mixinConfigs).orEmpty()
    }

    private fun rejectClassTweakerName(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val default = ext.defaultClassTweaker()
        project.afterEvaluate {
            val name = ext.classTweaker.orNull ?: return@afterEvaluate
            if (name != default) {
                throw GradleException(
                    "polyfrost { classTweaker = \"$name\" } only works on Fabric and Ornithe nodes. ${ctx.nodeName} turns $default " +
                        "into its access transformer, so rename the class tweaker to $default, or leave ${ctx.nodeName} out.",
                )
            }
        }
    }

    private fun addKotlinForForge(project: Project, ctx: ModContext, platform: LoaderPlatform) {
        project.pluginManager.withPlugin(KOTLIN_JVM) {
            val version = ctx.prop(KFF_KEY) ?: throw GradleException(
                "[polyfrost:$KFF_RULE] ${ctx.nodeName} uses Kotlin, but there is no Kotlin for Forge build for " +
                    "${ctx.loader.displayName} on Minecraft ${ctx.mcVersion}. Remove ${ctx.nodeName} with " +
                    "polyfrost { exclude(\"${ctx.nodeName}\") } in settings.gradle.kts, or set $KFF_KEY = \"<version>\" " +
                    "under [\"${ctx.nodeName}\"] in stonecutter.properties.toml.",
            )
            project.dependencies.add(platform.implementationModsConfiguration, "${kotlinForForgeModule(ctx.loader)}:$version")
            KotlinForForgeApi.configure(project, ctx, kotlinForForgeModule(ctx.loader), version)
        }
    }

    private fun addDependencies(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val deps = project.dependencies
        addLater(project, "implementation") {
            if (!ext.oneconfigEnabled.get()) return@addLater emptyList()
            listOf(deps.create("org.polyfrost.oneconfig:${ctx.mcVersion}-${ctx.loader.id}:${ctx.requireProp("deps.oneconfig")}"))
        }
        addLater(project, "compileOnly") {
            if (!ext.oneconfigEnabled.get()) return@addLater emptyList()
            val version = ctx.requireProp("deps.oneconfig")
            ext.oneconfigModules.get().distinct().map { deps.create("org.polyfrost.oneconfig:$it:$version") }
        }
    }

    private fun addLater(project: Project, configuration: String, dependencies: () -> List<Dependency>) {
        project.configurations.named(configuration) {
            this.dependencies.addAllLater(project.provider(dependencies))
        }
    }

    private fun placeholderValues(ext: PolyfrostExtension, ctx: ModContext): Map<String, String> = mapOf(
        "mod_id" to ctx.modId,
        "mod_name" to ctx.modName,
        "mod_version" to ctx.buildVersion,
        "mod_description" to ctx.modDescription,
        "java_version" to ctx.requiredJava.majorVersion,
        "oneconfig_version" to ctx.prop("deps.oneconfig").orEmpty(),
        "minecraft_version_range" to ctx.requireProp("mod.mc_compat"),
        "loader_version" to loaderVersionOf(ctx),
    ) + ext.modJson.properties.get()

    private fun planJson(ext: PolyfrostExtension, ctx: ModContext): String {
        val entries = ext.modJson.loaders.associate {
            it.name to LoaderEntries(it.mixins.get(), it.depends.get(), it.accessWidenerEnabled.get(), it.entrypoints.get(), it.fields.get())
        }
        return ModJsonTransform.encode(ModJsonTransform.plan(ctx.loader.id, entries))
    }

    private fun preparedModJson(project: Project, ext: PolyfrostExtension, ctx: ModContext): String? {
        val source = project.rootDir.resolve("src/main/resources/$MOD_JSON")
        if (!source.isFile) return null
        return ModJsonText.prepare(source.readText(Charsets.UTF_8), placeholderValues(ext, ctx), planJson(ext, ctx))
    }

    private fun handWritten(project: Project, ctx: ModContext): File =
        project.rootDir.resolve("src/main/resources/${ModsToml.fileName(ctx.loader)}")

    private fun registerModsToml(
        project: Project,
        ext: PolyfrostExtension,
        ctx: ModContext,
        accessTransformer: Boolean,
    ): TaskProvider<GenerateModsToml>? {
        if (handWritten(project, ctx).isFile) return null
        val source = project.rootDir.resolve("src/main/resources/$MOD_JSON")
        return project.tasks.register(GENERATE_MODS_TOML, GenerateModsToml::class.java) {
            group = "build"
            description = "Writes ${ModsToml.fileName(ctx.loader)} for ${ctx.loader.displayName} from src/main/resources/$MOD_JSON."
            if (source.isFile) modJson.set(source)
            placeholders.set(project.provider { placeholderValues(ext, ctx) })
            plan.set(project.provider { planJson(ext, ctx) })
            loader.set(ctx.loader.id)
            loaderVersion.set(project.provider { loaderVersionOf(ctx) })
            minecraftRange.set(project.provider { minecraftRangeOf(ctx) })
            kotlinForForge.set(project.provider { if (project.pluginManager.hasPlugin(KOTLIN_JVM)) ctx.prop(KFF_KEY) else null })
            this.accessTransformer.set(accessTransformer)
            ctx.prop(PACK_FORMAT_KEY)?.takeUnless { project.rootDir.resolve("src/main/resources/$PACK_MCMETA").isFile }?.let {
                packFormat.set(it.toInt())
                packDescription.set(ctx.modName)
            }
            outputDir.set(project.layout.buildDirectory.dir("generated/polyfrost/modsToml"))
        }
    }

    private fun minecraftRangeOf(ctx: ModContext): String {
        val compat = ctx.requireProp("mod.mc_compat")
        return MavenRanges.fromFabric(compat) ?: throw GradleException(
            "[polyfrost:${ModsToml.RULE}] mod.mc_compat = \"$compat\" for ${ctx.nodeName} has no Maven range form, " +
                "so ${ctx.loader.displayName} cannot check the Minecraft version. Write it as \"<version>\", \">=<a> <=<b>\" or \"~<version>\".",
        )
    }

    private fun configureResources(
        project: Project,
        ext: PolyfrostExtension,
        ctx: ModContext,
        modsToml: TaskProvider<GenerateModsToml>?,
        accessTransformer: Provider<RegularFile>?,
    ) {
        val handWritten = handWritten(project, ctx)
        val modJsonProperties = project.provider { placeholderValues(ext, ctx) }
        project.tasks.named("processResources", ProcessResources::class.java) {
            inputs.property("polyfrostModJsonProperties", modJsonProperties)
            filesMatching(MOD_JSON) { expand(modJsonProperties.get()) }
            if (modsToml != null) from(modsToml)
            if (accessTransformer != null) from(accessTransformer) { into(AccessTransformers.PATH.substringBeforeLast('/')) }
            if (handWritten.isFile) {
                val props = mapOf("mod_id" to ctx.modId, "mod_name" to ctx.modName, "mod_version" to ctx.buildVersion)
                inputs.properties(props)
                filesMatching(ModsToml.fileName(ctx.loader)) { expand(props) }
            }
            exclude(ModsToml.fileName(otherLoader(ctx.loader)))
        }
    }

    private fun otherLoader(loader: ModLoader): ModLoader = if (loader == ModLoader.FORGE) ModLoader.NEOFORGE else ModLoader.FORGE

    private fun configureJar(project: Project, ctx: ModContext) {
        project.tasks.named("jar", Jar::class.java) {
            exclude(MOD_JSON, "${ctx.modId}.ct")
        }
    }

    private fun registerBuildAndCollect(project: Project, ctx: ModContext, platform: LoaderPlatform) {
        project.tasks.register("buildAndCollect", Copy::class.java) {
            group = "build"
            description = "Builds the mod jar and sources jar and copies them to build/libs/<mod version>/ in the root project."
            inputs.property("version", ctx.modVersion)
            from(platform.modJar(project).flatMap { it.archiveFile }, platform.modSourcesJar(project).flatMap { it.archiveFile })
            into(project.rootBuildDirectory.dir("libs/${ctx.modVersion}"))
        }
    }
}

object ModJsonText {
    fun prepare(text: String, placeholders: Map<String, String>, plan: String): String {
        val expanded = placeholders.entries.fold(text) { acc, (key, value) -> acc.replace("\${$key}", value) }
        return ModJsonTransform.apply(expanded, ModJsonTransform.decode(plan))
    }
}

@CacheableTask
abstract class GenerateModsToml : DefaultTask() {
    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val modJson: RegularFileProperty

    @get:Input
    abstract val placeholders: MapProperty<String, String>

    @get:Input
    abstract val plan: Property<String>

    @get:Input
    abstract val loader: Property<String>

    @get:Input
    abstract val loaderVersion: Property<String>

    @get:Input
    abstract val minecraftRange: Property<String>

    @get:Input
    @get:Optional
    abstract val kotlinForForge: Property<String>

    @get:Input
    abstract val accessTransformer: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val packFormat: Property<Int>

    @get:Input
    @get:Optional
    abstract val packDescription: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val kind = ModLoader.fromId(loader.get()) ?: error("Unknown loader ${loader.get()}")
        val target = ModsToml.fileName(kind)
        val source = modJson.orNull?.asFile?.takeIf(File::isFile) ?: throw GradleException(
            "[polyfrost:${ModsToml.RULE}] $path found no src/main/resources/fabric.mod.json. polyfrost-gradle writes $target from it, " +
                "so add fabric.mod.json, or write src/main/resources/$target yourself.",
        )
        val text = ModJsonText.prepare(source.readText(Charsets.UTF_8), placeholders.get(), plan.get())
        val toml = ModsToml.generate(
            text,
            ModsTomlOptions(kind, loaderVersion.get(), minecraftRange.get(), kotlinForForge.orNull, accessTransformer.get()),
        )
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        File(dir, target).apply { parentFile.mkdirs() }.writeText(toml, Charsets.UTF_8)
        packFormat.orNull?.let { format ->
            val inner = JsonObject().apply {
                addProperty("description", packDescription.getOrElse(""))
                addProperty("pack_format", format)
            }
            val pack = JsonObject().apply { add("pack", inner) }
            File(dir, "pack.mcmeta").writeText("$pack\n", Charsets.UTF_8)
        }
    }
}

@CacheableTask
abstract class WriteAccessTransformer : DefaultTask() {
    @get:Input
    abstract val text: Property<String>

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(text.get(), Charsets.UTF_8)
        }
    }
}
