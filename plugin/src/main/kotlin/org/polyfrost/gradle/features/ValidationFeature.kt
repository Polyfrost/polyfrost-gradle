package org.polyfrost.gradle.features

import java.io.File
import net.fabricmc.loom.api.LoomGradleExtensionAPI
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.jvm.tasks.ProcessResources
import org.polyfrost.gradle.CheckTier
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.features.validation.FabricVersions
import org.polyfrost.gradle.features.validation.LoaderEntries
import org.polyfrost.gradle.features.validation.MixinConfigChecks
import org.polyfrost.gradle.features.validation.ModJsonChecks
import org.polyfrost.gradle.features.validation.ModJsonFilter
import org.polyfrost.gradle.features.validation.ModJsonPlan
import org.polyfrost.gradle.features.validation.ModJsonTransform
import org.polyfrost.gradle.features.validation.StrictJson
import org.polyfrost.gradle.features.validation.ValidateJsonResources
import org.polyfrost.gradle.features.validation.ValidateLang
import org.polyfrost.gradle.features.validation.ValidateMixinConfigs
import org.polyfrost.gradle.features.validation.ValidateMixins
import org.polyfrost.gradle.features.validation.ValidateModEntry
import org.polyfrost.gradle.features.validation.ValidateModJson
import org.polyfrost.gradle.features.validation.ValidationRules
import org.polyfrost.gradle.features.validation.ValidationTask

object ValidationFeature : Feature {
    override val name: String = "validation"

    override val rules: List<Rule> = ValidationRules.all

    private const val PROCESS_RESOURCES = "processResources"
    private const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"
    private const val LOOM_VALIDATE_ACCESS_WIDENER = "validateAccessWidener"
    private const val JAVA_PLACEHOLDER = "\${java}"
    private const val MOD_JSON = "fabric.mod.json"
    private const val PROCESSED_CLASS_TWEAKER = "build/processed.ct"
    private const val COMPILE_CLASSPATH = "compileClasspath"
    private const val REMAPPED_GROUP = "remapped."
    private val remappedSuffix = Regex("-[0-9a-f]{8}$")

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val entries = project.provider { loaderEntries(ext) }
        val plan = entries.map { ModJsonTransform.plan(ctx.loader.id, it) }
        project.afterEvaluate {
            ModJsonTransform.loaderError(ext.modJson.loaders.names)?.let { throw GradleException(it) }
            ModJsonTransform.overlapError(loaderEntries(ext))?.let { throw GradleException(it) }
        }
        configureResources(project, ctx, entries, plan)
        configureAccessWidener(project, ext, ctx, plan)
        registerTasks(project, ext, ctx)
    }

    private fun loaderEntries(ext: PolyfrostExtension): Map<String, LoaderEntries> =
        ext.modJson.loaders.associate {
            it.name to LoaderEntries(it.mixins.get(), it.depends.get(), it.accessWidenerEnabled.get(), it.entrypoints.get(), it.fields.get())
        }

    /**
     * The mixin configs this node loads: those fabric.mod.json lists plus the per-loader ones from `modJson { }`.
     */
    fun mixinConfigs(project: Project, ext: PolyfrostExtension, ctx: ModContext): Set<String> =
        mixinConfigs(readModJson(project.rootProject.file("src/main/resources/$MOD_JSON"), placeholders(ctx)), loaderEntries(ext))

    private fun mixinConfigs(modJson: String?, entries: Map<String, LoaderEntries>): Set<String> {
        val listed = modJson?.let { text -> runCatching { MixinConfigChecks.configsOf(StrictJson.parse(text).value) }.getOrNull() }
        return (listed.orEmpty() + entries.values.flatMap { it.mixins }).toSet()
    }

    private fun readModJson(file: File, placeholders: Map<String, String>): String? =
        file.takeIf(File::isFile)?.readText(Charsets.UTF_8)?.let { expand(it, placeholders) }

    private fun placeholders(ctx: ModContext): Map<String, String> = mapOf(
        "mod_id" to ctx.modId,
        "mod_name" to ctx.modName,
        "mod_version" to ctx.buildVersion,
        "mod_description" to ctx.modDescription,
        "java_version" to ctx.requiredJava.majorVersion,
    )

    private fun configureResources(
        project: Project,
        ctx: ModContext,
        entries: Provider<Map<String, LoaderEntries>>,
        plan: Provider<ModJsonPlan>,
    ) {
        val sourceModJson = project.rootProject.file("src/main/resources/$MOD_JSON")
        val javaLevel = "JAVA_${ctx.requiredJava.majorVersion}"
        val placeholders = placeholders(ctx)
        val encodedPlan = plan.map(ModJsonTransform::encode)
        project.tasks.named(PROCESS_RESOURCES, ProcessResources::class.java) {
            inputs.property("polyfrostModJsonPlan", encodedPlan)
            inputs.property("polyfrostMixinJava", javaLevel)
            val source = lazy { readModJson(sourceModJson, placeholders) }
            val mixinConfigs = lazy { mixinConfigs(source.value, entries.get()) }
            val excluded = lazy { source.value?.let { ModJsonTransform.excludedFiles(it, plan.get()) }.orEmpty() }
            filesMatching(MOD_JSON) {
                if (!plan.get().isEmpty) filter(mapOf("plan" to encodedPlan.get()), ModJsonFilter::class.java)
            }
            eachFile {
                if (path in mixinConfigs.value) filter { line -> line.replace(JAVA_PLACEHOLDER, javaLevel) }
            }
            exclude { it.path in excluded.value }
        }
    }

    private fun configureAccessWidener(project: Project, ext: PolyfrostExtension, ctx: ModContext, plan: Provider<ModJsonPlan>) {
        if (ctx.isForgeLike) return
        val resources = project.rootProject.layout.projectDirectory.dir("src/main/resources")
        val classTweaker = ext.classTweakerName().map { resources.file(it).asFile }
        val loom = project.extensions.getByType(LoomGradleExtensionAPI::class.java)
        loom.accessWidenerPath.set(
            project.layout.file(
                classTweaker.flatMap { file ->
                    plan.map { if (it.remove.accessWidener || !file.exists()) null else ctx.sc.process(file, PROCESSED_CLASS_TWEAKER) }
                },
            ),
        )
    }

    private fun registerTasks(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val resources = project.files(project.tasks.named(PROCESS_RESOURCES))
        val classes = project.extensions.getByType(SourceSetContainer::class.java).getByName("main").output.classesDirs
        val reports = project.layout.buildDirectory.dir("reports/polyfrost/validation")
        val root = project.rootProject.layout.projectDirectory

        fun <T : ValidationTask> register(name: String, type: Class<T>, description: String, configure: T.() -> Unit) {
            val task = project.tasks.register(name, type) {
                group = PolyCheck.GROUP
                this.description = description
                this.resources.from(resources)
                rootDir.set(root)
                report.set(reports.map { it.file("$name.txt") })
                problemReport.set(PolyCheck.problemsFile(project, name))
                configure()
            }
            wire(project, task)
        }

        register("validateJsonResources", ValidateJsonResources::class.java, "Checks that every processed .json and .mcmeta resource is strict JSON.") {}
        register("validateMixinConfigs", ValidateMixinConfigs::class.java, "Checks the settings of every mixin config fabric.mod.json loads.") {
            requiredJava.set(ctx.requiredJava.majorVersion.toInt())
            optionalConfigs.set(ext.modJson.optionalMixinConfigs)
        }
        register("validateMixins", ValidateMixins::class.java, "Checks that every @Mixin class is listed in a mixin config and every listed class exists.") {
            this.classes.from(classes)
        }
        register("validateModJson", ValidateModJson::class.java, "Checks fabric.mod.json fields, entrypoints, referenced files and dependency bounds.") {
            this.classes.from(classes)
            modId.set(ctx.modId)
            modVersion.set(ctx.buildVersion)
            compiledVersions.set(compiledVersions(project, ctx))
            checkEntrypoints.set(!ctx.isForgeLike)
            kotlin.set(project.provider { !ctx.isForgeLike && project.pluginManager.hasPlugin(KOTLIN_JVM) })
        }
        register("validateLang", ValidateLang::class.java, "Checks this mod's lang files against the translation keys its code uses.") {
            this.classes.from(classes)
            modId.set(ctx.modId)
            ignoredKeys.set(ext.lint.ignoredLangKeys)
        }

        if (ctx.isForgeLike) {
            register("validateModEntry", ValidateModEntry::class.java, "Checks that a class carries @Mod with this mod's id.") {
                this.classes.from(classes)
                modId.set(ctx.modId)
                loader.set(ctx.loader.id)
            }
        }

        if (LOOM_VALIDATE_ACCESS_WIDENER in project.tasks.names) wire(project, project.tasks.named(LOOM_VALIDATE_ACCESS_WIDENER))
    }

    private fun wire(project: Project, task: TaskProvider<*>) {
        PolyCheck.check(project, task, CheckTier.NODE)
        project.tasks.named("check") { dependsOn(task) }
    }

    private fun compiledVersions(project: Project, ctx: ModContext): Provider<Map<String, String>> = project.provider {
        val found = linkedMapOf<String, String>()
        val configuration = project.configurations.findByName(COMPILE_CLASSPATH) ?: return@provider found
        configuration.incoming.resolutionResult.allComponents.forEach { component ->
            val id = component.id as? ModuleComponentIdentifier ?: return@forEach
            val remapped = id.group.startsWith(REMAPPED_GROUP)
            val group = id.group.removePrefix(REMAPPED_GROUP)
            val module = if (remapped) id.module.replace(remappedSuffix, "") else id.module
            val key = libraryKey(group, module, ctx) ?: return@forEach
            found.merge(key, id.version) { a, b -> if (FabricVersions.compare(a, b) >= 0) a else b }
        }
        found
    }

    private fun libraryKey(group: String, module: String, ctx: ModContext): String? {
        val node = "${ctx.mcVersion}-${ctx.loader.id}"
        return when {
            group == "org.polyfrost.oneconfig" && module == node -> ModJsonChecks.ONECONFIG
            group == "net.fabricmc" && module == "fabric-loader" -> ModJsonChecks.FABRIC_LOADER
            group == "net.fabricmc.fabric-api" && module == "fabric-api" -> ModJsonChecks.FABRIC_API
            group == "org.polyfrost" && (module == "polycompose" || module == "polycompose-$node") -> ModJsonChecks.POLYCOMPOSE
            else -> null
        }
    }

    private fun expand(text: String, placeholders: Map<String, String>): String =
        placeholders.entries.fold(text) { acc, (key, value) -> acc.replace("\${$key}", value) }
}
