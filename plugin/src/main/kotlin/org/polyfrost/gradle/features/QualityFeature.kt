package org.polyfrost.gradle.features

import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import dev.kikugie.stonecutter.controller.StonecutterControllerExtension
import net.ltgt.gradle.errorprone.ErrorProneOptions
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.SourceDirectorySet
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.polyfrost.gradle.BuildState
import org.polyfrost.gradle.CheckTier
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.LintSpec
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PluginInfo
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.features.quality.CodeCheckTask
import org.polyfrost.gradle.features.quality.DetektConfigTask
import org.polyfrost.gradle.features.quality.DetektWorker
import org.polyfrost.gradle.features.quality.ErrorProneSettings
import org.polyfrost.gradle.features.quality.InlineStonecutterCheckTask
import org.polyfrost.gradle.features.quality.QualityRules
import org.polyfrost.gradle.features.quality.SuppressionReasonCheckTask
import org.polyfrost.gradle.features.quality.UnusedImportCheckTask
import org.polyfrost.gradle.features.quality.UnusedImportReportTask
import org.polyfrost.gradle.features.quality.VersionExemptions
import org.polyfrost.gradle.features.quality.WildcardImportCheckTask
import org.polyfrost.gradle.rootBuildDirectory
import org.polyfrost.gradle.rootDirectory

class QualityTarget(
    val modId: Provider<String>,
    val nullSafePackages: Provider<Set<String>>,
    val mcVersion: String?,
    val loader: String?,
    val eval: (String) -> Boolean,
    val detektActive: Boolean,
    val activeNode: Boolean,
    val lint: LintSpec,
    val prop: (String) -> String,
)

object QualityFeature : Feature {
    override val name: String = "quality"

    override val rules: List<Rule> get() = QualityRules.all

    const val WARN_ONLY_PROPERTY = "polyfrost.lint.warnOnly"
    const val UNUSED_IMPORT_REPORT = "polyfrostUnusedImportReport"
    const val UNUSED_IMPORTS = "polyfrostUnusedImports"
    const val WILDCARD_IMPORTS = "polyfrostWildcardImports"
    const val SUPPRESSION_REASONS = "polyfrostSuppressionReasons"
    const val INLINE_STONECUTTER = "polyfrostInlineStonecutter"
    const val CODE = "polyfrostCode"
    const val DETEKT_CONFIG = "polyfrostDetektConfig"
    const val DETEKT_OTHER_NODES_CONFIG = "polyfrostDetektOtherNodesConfig"

    private const val ERRORPRONE_PLUGIN = "net.ltgt.errorprone"
    private val DIAGNOSTIC_LIMITS = listOf("-Xmaxerrs", "100000", "-Xmaxwarns", "100000")
    private const val DETEKT_PLUGIN = "me.daecole.daetekt"
    private const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"
    private const val COMPOSE_COMPILER = "org.jetbrains.kotlin.plugin.compose"
    private const val DETEKT_TASK = "detekt"
    private const val DETEKT_PLUGINS = "detektPlugins"
    private const val KSP_OUTPUT = "/build/generated/ksp/"
    private const val SMOKE_DETEKT_SUFFIX = "PolyfrostSmoke"
    private const val STONECUTTER_GENERATE = "stonecutterGenerate"

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val target = QualityTarget(
            project.provider { ctx.modId },
            project.provider { setOfNotNull(PolyProperties.of(project).defaultGroup, ctx.modGroup) },
            ctx.mcVersion,
            ctx.loader.id,
            ctx::eval,
            ctx.isActive || PolyCheck.allNodesRequested(project),
            ctx.isActive,
            ext.lint,
            { key -> ctx.requireProp(key) },
        )
        configure(project, target) { check -> PolyCheck.check(project, check, CheckTier.NODE) }
        registerUnusedImportReport(project, ctx)
        project.tasks.named("check") { dependsOn(":$WILDCARD_IMPORTS", ":$SUPPRESSION_REASONS", ":$INLINE_STONECUTTER") }
    }

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) {
        val warnOnly = warnOnly(project)
        val controller = project.extensions.getByType(StonecutterControllerExtension::class.java)
        val nodes = project.provider { controller.versions.map { it.project } }

        val sources = project.fileTree("src") { include("**/*.java", "**/*.kt") }
        PolyCheck.check(project, registerWildcardImports(project, sources, warnOnly), CheckTier.SOURCE)
        PolyCheck.check(project, registerSuppressionReasons(project, sources, warnOnly), CheckTier.SOURCE)
        PolyCheck.check(project, registerInlineStonecutter(project, sources, warnOnly), CheckTier.SOURCE)

        val unused = project.tasks.register(UNUSED_IMPORTS, UnusedImportCheckTask::class.java) {
            group = PolyCheck.GROUP
            description = "Fails on imports that are unused on every Minecraft version node."
            this.nodes.set(nodes)
            reportDir.set(unusedImportReportDir(project))
            this.warnOnly.set(warnOnly)
            summary.set(project.layout.buildDirectory.file("polyfrost/unused-imports.txt"))
            problems.set(PolyCheck.problemsFile(project, UNUSED_IMPORTS))
            val state = BuildState.of(project)
            dependsOn(
                nodes.map { list ->
                    state.requireEveryProject(project)
                    list.filter(state.unusedImportNodes::contains).map { node -> ":$node:$UNUSED_IMPORT_REPORT" }
                },
            )
        }
        PolyCheck.check(project, unused, CheckTier.SOURCE)
    }

    fun configure(project: Project, target: QualityTarget, wire: (TaskProvider<out Task>) -> Unit) {
        val warnOnly = warnOnly(project)
        configureErrorProne(project, target, warnOnly)
        configureJavac(project, target, warnOnly)
        val code = registerCode(project, warnOnly)
        wire(code)
        project.tasks.named("check") { dependsOn(code) }
        project.pluginManager.withPlugin(KOTLIN_JVM) {
            configureKotlin(project, target, warnOnly)
            val detekt = configureDetekt(project, target, warnOnly)
            wire(detekt)
            project.tasks.named("check") { dependsOn(detekt) }
        }
    }

    fun registerWildcardImports(
        project: Project,
        sources: Any,
        warnOnly: Provider<Boolean> = warnOnly(project),
    ): TaskProvider<WildcardImportCheckTask> = project.tasks.register(WILDCARD_IMPORTS, WildcardImportCheckTask::class.java) {
        group = PolyCheck.GROUP
        description = "Fails on wildcard imports in the sources, including Stonecutter-commented ones."
        this.sources.from(sources)
        rootDir.set(project.rootDirectory)
        this.warnOnly.set(warnOnly)
        summary.set(project.layout.buildDirectory.file("polyfrost/wildcard-imports.txt"))
        problems.set(PolyCheck.problemsFile(project, WILDCARD_IMPORTS))
    }

    /**
     * Registers the check that every `@SuppressWarnings` and `@Suppress` in [sources] and the project's build scripts
     * carries a comment.
     */
    fun registerSuppressionReasons(
        project: Project,
        sources: Any,
        warnOnly: Provider<Boolean> = warnOnly(project),
    ): TaskProvider<SuppressionReasonCheckTask> = project.tasks.register(SUPPRESSION_REASONS, SuppressionReasonCheckTask::class.java) {
        group = PolyCheck.GROUP
        description = "Fails on @SuppressWarnings and @Suppress without a comment that says why."
        this.sources.from(
            sources,
            project.fileTree(project.projectDir) { include("*.gradle.kts") },
            project.fileTree("gradle") { include("**/*.gradle.kts") },
            project.fileTree("buildSrc") { include("*.gradle.kts", "src/**/*.java", "src/**/*.kt") },
        )
        rootDir.set(project.rootDirectory)
        this.warnOnly.set(warnOnly)
        summary.set(project.layout.buildDirectory.file("polyfrost/suppression-reasons.txt"))
        problems.set(PolyCheck.problemsFile(project, SUPPRESSION_REASONS))
    }

    fun registerInlineStonecutter(
        project: Project,
        sources: Any,
        warnOnly: Provider<Boolean> = warnOnly(project),
    ): TaskProvider<InlineStonecutterCheckTask> = project.tasks.register(INLINE_STONECUTTER, InlineStonecutterCheckTask::class.java) {
        group = PolyCheck.GROUP
        description = "Fails on Stonecutter comments in the middle of a line."
        this.sources.from(sources)
        rootDir.set(project.rootDirectory)
        this.warnOnly.set(warnOnly)
        summary.set(project.layout.buildDirectory.file("polyfrost/inline-stonecutter.txt"))
        problems.set(PolyCheck.problemsFile(project, INLINE_STONECUTTER))
    }

    private fun registerCode(project: Project, warnOnly: Provider<Boolean>): TaskProvider<CodeCheckTask> {
        val sourceSets = project.extensions.getByType(SourceSetContainer::class.java)
            .matching { !it.name.contains("test", ignoreCase = true) && it.name != TestFeature.SMOKE_SOURCE_SET }
        return project.tasks.register(CODE, CodeCheckTask::class.java) {
            group = PolyCheck.GROUP
            description = "Checks the compiled code for raw OpenGL and Vulkan calls, raw input constants, and threads that are not daemons."
            sourceSets.forEach { sourceSet ->
                classes.from(sourceSet.output.classesDirs)
                sources.from(sourceSet.java, sourceSet.extensions.findByName("kotlin") as? SourceDirectorySet ?: emptyList<Any>())
                libraries.from(sourceSet.compileClasspath)
            }
            rootDir.set(project.rootDirectory)
            this.warnOnly.set(warnOnly)
            summary.set(project.layout.buildDirectory.file("reports/polyfrost/code.txt"))
            problems.set(PolyCheck.problemsFile(project, CODE))
        }
    }

    fun warnOnly(project: Project): Provider<Boolean> =
        PolyProperties.provider(project, WARN_ONLY_PROPERTY).map(String::toBoolean).orElse(false)

    private fun unusedImportReportDir(project: Project) = project.rootBuildDirectory.dir("polyfrost/unused-imports")

    private fun configureErrorProne(project: Project, target: QualityTarget, warnOnly: Provider<Boolean>) {
        project.pluginManager.apply(ERRORPRONE_PLUGIN)
        val deps = project.dependencies
        val version = target.prop("deps.errorprone")
        deps.add("errorprone", "com.google.errorprone:error_prone_core:$version")
        deps.add("errorprone", "com.uber.nullaway:nullaway:${target.prop("deps.nullaway")}")
        deps.add("errorprone", "${PluginInfo.GROUP}:mixin-lint:${PluginInfo.version}")
        deps.add("compileOnly", "${PluginInfo.GROUP}:annotations:${PluginInfo.version}")
        val annotations = listOf(
            "com.google.errorprone:error_prone_annotations:$version",
            "org.jspecify:jspecify:${target.prop("deps.jspecify")}",
        )
        annotations.forEach {
            deps.add("compileOnly", it)
            deps.add("testCompileOnly", it)
        }

        val args = project.provider {
            ErrorProneSettings.args(
                target.modId.orNull,
                target.mcVersion,
                target.loader,
                target.lint.errors.get(),
                target.lint.warnings.get(),
                target.lint.disabled.get(),
                target.nullSafePackages.get(),
                target.lint.javaPackages.get(),
                target.lint.noMixinPackages.get(),
                target.lint.allowMixinPackages.get(),
                warnOnly.get(),
            )
        }
        project.tasks.withType(JavaCompile::class.java).configureEach {
            val errorprone = (options as ExtensionAware).extensions.getByType(ErrorProneOptions::class.java)
            errorprone.disableWarningsInGeneratedCode.set(true)
            errorprone.errorproneArgs.addAll(args)
        }
    }

    private fun configureJavac(project: Project, target: QualityTarget, warnOnly: Provider<Boolean>) {
        val javaLint = VersionExemptions.javacArgs(target.eval) + DIAGNOSTIC_LIMITS
        val werror = target.lint.javaWarningsAsErrors.zip(warnOnly) { enabled, relaxed -> enabled && !relaxed }
        project.tasks.withType(JavaCompile::class.java).configureEach {
            options.compilerArgumentProviders.add(
                CommandLineArgumentProvider { javaLint + if (werror.get()) listOf("-Werror") else emptyList() },
            )
        }
    }

    private fun configureKotlin(project: Project, target: QualityTarget, warnOnly: Provider<Boolean>) {
        val warningLevels = VersionExemptions.kotlinArgs(target.eval)
        val werror = target.lint.kotlinWarningsAsErrors.zip(warnOnly) { enabled, relaxed -> enabled && !relaxed }
        project.tasks.withType(KotlinCompile::class.java).configureEach {
            compilerOptions {
                allWarningsAsErrors.set(werror)
                extraWarnings.set(true)
                progressiveMode.set(true)
                freeCompilerArgs.add("-Xrender-internal-diagnostic-names")
                freeCompilerArgs.addAll(warningLevels)
            }
        }
    }

    private fun configureDetekt(project: Project, target: QualityTarget, warnOnly: Provider<Boolean>): TaskProvider<Task> {
        project.pluginManager.apply(DETEKT_PLUGIN)
        val curated = project.tasks.register(DETEKT_CONFIG, DetektConfigTask::class.java) {
            output.set(project.layout.buildDirectory.file("polyfrost/detekt/polyfrost-detekt.yml"))
        }
        val repoConfig = project.rootDir.resolve("config/detekt/detekt.yml")
        val baseline = project.rootDir.resolve("config/detekt/baseline.xml")
        project.extensions.getByType(DetektExtension::class.java).apply {
            buildUponDefaultConfig.set(true)
            config.setFrom(curated.flatMap { it.output })
            if (repoConfig.exists()) config.from(repoConfig)
            if (!target.activeNode) {
                val otherNodes = project.tasks.register(DETEKT_OTHER_NODES_CONFIG, DetektConfigTask::class.java) {
                    content.set(DetektConfigTask.text(DetektConfigTask.OTHER_NODES_RESOURCE))
                    output.set(project.layout.buildDirectory.file("polyfrost/detekt/polyfrost-detekt-other-nodes.yml"))
                }
                config.from(otherNodes.flatMap { it.output })
            }
            if (baseline.exists()) this.baseline.set(baseline)
            basePath.set(project.rootDirectory)
            ignoreFailures.set(warnOnly)
            analysisSessions.convention(DetektWorker.threads)
        }
        // rules built for upstream Detekt bring its engine along, whose classes clash with the fork's
        project.configurations.named(DETEKT_PLUGINS) { exclude(mapOf("group" to "dev.detekt")) }
        project.pluginManager.withPlugin(COMPOSE_COMPILER) {
            project.dependencies.add(DETEKT_PLUGINS, "io.nlopez.compose.rules:detekt:${target.prop("deps.compose_rules")}")
        }

        DetektWorker.configure(project)

        val typeResolved = project.tasks.withType(Detekt::class.java)
            .matching { it.name != DETEKT_TASK && !it.name.endsWith("SourceSet") && !it.name.endsWith(SMOKE_DETEKT_SUFFIX) }
        val sourceSets = project.extensions.findByType(SourceSetContainer::class.java)
        project.tasks.withType(Detekt::class.java).configureEach {
            if (!target.detektActive || name == DETEKT_TASK || name.endsWith("SourceSet") || name.endsWith(SMOKE_DETEKT_SUFFIX)) enabled = false
            // the detekt plugin passes the source directories, which loses the source set's excludes
            val sourceSet = sourceSets?.findByName(name.removePrefix(DETEKT_TASK).replaceFirstChar(Char::lowercaseChar))
            (sourceSet?.extensions?.findByName("kotlin") as? SourceDirectorySet)?.let(::setSource)
            exclude { it.file.invariantSeparatorsPath.contains(KSP_OUTPUT) }
        }
        return project.tasks.named(DETEKT_TASK) {
            if (target.detektActive) dependsOn(typeResolved)
        }
    }

    private fun registerUnusedImportReport(project: Project, ctx: ModContext) {
        BuildState.of(project).unusedImportNodes.add(ctx.nodeName)
        val generate = project.tasks.withType(Sync::class.java).matching { it.name.startsWith(STONECUTTER_GENERATE) }
        project.tasks.register(UNUSED_IMPORT_REPORT, UnusedImportReportTask::class.java) {
            group = PolyCheck.GROUP
            description = "Writes the imports unused on this Minecraft version, for the root $UNUSED_IMPORTS check."
            node.set(ctx.nodeName)
            sourceRoots.from(project.provider { generate.map { it.destinationDir } })
            dependsOn(generate)
            report.set(unusedImportReportDir(project).file("${ctx.nodeName}.json"))
        }
    }
}
