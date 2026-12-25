package org.polyfrost.gradle.features

import dev.kikugie.stonecutter.controller.StonecutterControllerExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.plugins.BasePluginExtension
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.tasks.Jar
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.jvm.toolchain.JvmVendorSpec
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.CompileUsingKotlinDaemon
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.polyfrost.gradle.CheckTier
import org.polyfrost.gradle.DaemonArgs
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.ModRepositories
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.ReplacementsSpec
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.VersionsJson
import org.polyfrost.gradle.features.loader.ForgeLike
import org.polyfrost.gradle.features.loader.LoaderPlatforms
import org.polyfrost.gradle.features.loader.ModsToml
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseNames
import java.io.File

object CoreFeature : Feature {
    override val name: String = "core"

    override val rules: List<Rule> = listOf(
        Rule(
            "core.mod-properties",
            "polyfrost",
            Severity.ERROR,
            "stonecutter.properties.toml must set mod.id, mod.name and mod.version.",
            "Add the missing mod.* key at the top of stonecutter.properties.toml.",
        ),
        Rule(
            "core.pinned-loom",
            "polyfrost",
            Severity.ERROR,
            "loomx.loom_version has no effect, because polyfrost-gradle ships its own Fabric Loom.",
            "Remove loomx.loom_version and update the polyfrost-gradle version to change Loom.",
        ),
        Rule(
            "core.missing-version-property",
            "polyfrost",
            Severity.ERROR,
            "A dependency version is in neither stonecutter.properties.toml nor the polyfrost-gradle catalog.",
            "Add the key under the matching [\"<minecraft version>\"] or [\"<node>\"] table in stonecutter.properties.toml.",
        ),
        Rule(
            "core.node-name",
            "polyfrost",
            Severity.ERROR,
            "Every Stonecutter node is named <minecraft version>-<loader>, and the loader comes from that suffix.",
            "Rename the node, e.g. 1.21.11-fabric or 1.8.9-ornithe, in polyfrost { versions(...) } and stonecutter active.",
        ),
        Rule(
            ForgeLike.KFF_RULE,
            "polyfrost",
            Severity.ERROR,
            "A Kotlin mod on NeoForge or Forge needs Kotlin for Forge at deps.kotlinforforge for that node.",
            "Leave that node out with polyfrost { exclude(\"<node>\") } in settings.gradle.kts, or set deps.kotlinforforge for it.",
        ),
        Rule(
            ForgeLike.AT_RULE,
            "polyfrost",
            Severity.WARNING,
            "NeoForge and Forge read access transformers, so <modid>.ct is converted; interface injection has no access transformer form.",
            "Replace inject-interface entries with a mixin that implements the interface, or keep them out of NeoForge and Forge nodes.",
        ),
        Rule(
            DaemonArgs.RULE,
            "polyfrost",
            Severity.WARNING,
            "The Gradle daemon should run with G1's idle full GC, so it hands memory back after a build, and with the javac " +
                "exports Error Prone needs, so Java compiles run in the daemon instead of one forked javac per node.",
            "Set org.gradle.jvmargs in gradle.properties to the line the warning prints, then run ./gradlew --stop once.",
        ),
        Rule(
            ForgePackages.RULE,
            "polyfrost",
            Severity.ERROR,
            "replacements { forgePackages() } is on by default. On Forge nodes it rewrites net.neoforged names into net.minecraftforge " +
                "ones, and back when you switch away, so the shared sources must only hold the NeoForge names.",
            "Write the NeoForge name, e.g. net.neoforged.fml.common.Mod for net.minecraftforge.fml.common.Mod, " +
                "or set replacements { forgePackages(false) } in stonecutter.gradle.kts.",
        ),
        Rule(
            ModsToml.RULE,
            "polyfrost",
            Severity.ERROR,
            "NeoForge and Forge nodes get META-INF/neoforge.mods.toml or META-INF/mods.toml written from fabric.mod.json.",
            "Give fabric.mod.json an id, version and license, and write depends versions as Fabric ranges such as \">=1.2.0\".",
        ),
    )

    private const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val platform = LoaderPlatforms.of(ctx)
        // a release has to use what everyone else can download, not a local build of the same version
        ModRepositories.configure(project.repositories, lwjglFromCentral = ctx.isOrnithe, local = !Release.requested(project))
        platform.applyPlugins(project, ctx)
        if (ctx.isForgeLike) ModRepositories.restrictModDev(project.repositories) else ModRepositories.restrictLoom(project.repositories)

        val jarTokens = ReleaseNames.values(ctx, ctx.buildVersion)
        ext.jarVersion.convention(if (ctx.isForgeLike) ReleaseNames.DEFAULT_FORGE_JAR_VERSION else ReleaseNames.DEFAULT_JAR_VERSION)
        project.version = LazyVersion(ext.jarVersion.map { ReleaseNames.renderIn(it, jarTokens, "jarVersion") })
        project.extensions.getByType(BasePluginExtension::class.java).archivesName.set(
            ext.jarName.map { ReleaseNames.renderIn(it, jarTokens, "jarName") },
        )

        configureJava(project, ext, ctx)
        platform.configure(project, ext, ctx)
        configureJar(project, ext, ctx)
        project.tasks.named("check") { dependsOn(":${ForgePackages.TASK}") }
        // these rewrite the shared src/, which a build in the same call would read half-written
        project.tasks.configureEach { mustRunAfter(":${FormatFeature.SPOTLESS_APPLY}", ":${FormatFeature.SPOTLESS_JAVA_APPLY}") }
    }

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) {
        warnAboutDaemonArgs(project)
        val controller = project.extensions.getByType(StonecutterControllerExtension::class.java)
        project.tasks.register("printVersions") {
            group = "help"
            description = "Prints every Stonecutter node (<minecraft version>-<loader>) as a JSON array, for CI matrices."
            val json = project.provider { VersionsJson.of(controller.versions.map { it.project }) }
            inputs.property("versions", json)
            doLast { println(json.get()) }
        }
        project.afterEvaluate { registerReplacements(controller, ext.replacements) }
        registerForgePackagesCheck(project, controller, ext.replacements)
    }

    private fun warnAboutDaemonArgs(project: Project) {
        val args = DaemonArgs.currentArgs()
        val missing = DaemonArgs.missing(args, DaemonArgs.errorProneReady())
        val detektInDaemon = project.providers.gradleProperty(DaemonArgs.DETEKT_WORKER_PROPERTY).orNull != "true"
        val mirrorMissing = project.providers.gradleProperty(DaemonArgs.MAVEN_MIRROR_PROPERTY)
            .orElse(project.providers.systemProperty(DaemonArgs.MAVEN_MIRROR_PROPERTY)).orNull != "true"
        if (missing.isEmpty() && !detektInDaemon && !mirrorMissing) return
        val heap = args.lastOrNull { it.startsWith("-Xmx") } ?: "-Xmx4G"
        project.logger.warn(DaemonArgs.warning(missing, detektInDaemon, mirrorMissing, heap))
    }

    private fun registerForgePackagesCheck(project: Project, controller: StonecutterControllerExtension, spec: ReplacementsSpec) {
        val hasForge = project.provider { controller.versions.any { ModLoader.ofNode(it.project) == ModLoader.FORGE } }
        val task = project.tasks.register(ForgePackages.TASK, ForgePackagesCheckTask::class.java) {
            group = PolyCheck.GROUP
            description = "Fails on net.minecraftforge names in the shared sources while replacements { forgePackages() } is on."
            sources.from(project.fileTree("src") { include("**/*.java", "**/*.kt") })
            rootDir.set(project.layout.projectDirectory)
            rewriteOn.set(spec.forgePackages.zip(hasForge) { on, forge -> on && forge })
            activeIsForge.set(project.provider { ModLoader.ofNode(controller.active?.project.orEmpty()) == ModLoader.FORGE })
            summary.set(project.layout.buildDirectory.file("polyfrost/forge-packages.txt"))
            problems.set(PolyCheck.problemsFile(project, ForgePackages.TASK))
        }
        PolyCheck.check(project, task, CheckTier.SOURCE)
    }

    private fun configureJava(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val java = ctx.requiredJava
        val javaExtension = project.extensions.getByType(JavaPluginExtension::class.java).apply {
            withSourcesJar()
            targetCompatibility = java
            sourceCompatibility = java
            toolchain {
                vendor.set(JvmVendorSpec.ADOPTIUM)
                languageVersion.set(JavaLanguageVersion.of(java.majorVersion))
            }
        }
        val toolchains = project.extensions.getByType(JavaToolchainService::class.java)
        val current = JavaVersion.current()
        val compiler = if (current >= maxOf(java, MIN_COMPILER)) {
            toolchains.compilerFor { languageVersion.set(JavaLanguageVersion.of(current.majorVersion)) }
        } else {
            toolchains.compilerFor {
                vendor.set(JvmVendorSpec.ADOPTIUM)
                languageVersion.set(JavaLanguageVersion.of(COMPILER.majorVersion))
            }
        }
        project.tasks.withType(JavaCompile::class.java).configureEach {
            options.release.set(java.majorVersion.toInt())
            javaCompiler.set(compiler)
        }
        project.afterEvaluate {
            val source = ext.javaSource.orNull?.let { JavaVersion.toVersion(it) }
            if (source == null || source == java) return@afterEvaluate
            javaExtension.sourceCompatibility = source
            val nodeJdk = toolchains.launcherFor(javaExtension.toolchain)
                .map { it.metadata.installationPath.asFile.absolutePath }
            val systemModules = SystemModules(nodeJdk, java.majorVersion)
            project.tasks.withType(JavaCompile::class.java).configureEach {
                options.release.unset()
                options.compilerArgumentProviders.add(systemModules)
            }
        }
        project.pluginManager.withPlugin(KOTLIN_JVM) {
            project.tasks.withType(KotlinCompile::class.java).configureEach {
                compilerOptions.jvmTarget.set(JvmTarget.fromTarget(java.majorVersion))
                // Kotlin otherwise calls into Intrinsics for every parameter and Java call result it takes as non-null
                compilerOptions.freeCompilerArgs.addAll("-Xno-param-assertions", "-Xno-call-assertions", "-Xno-receiver-assertions")
            }
            val daemonArgs = project.providers.gradleProperty(DaemonArgs.KOTLIN_DAEMON_PROPERTY)
                .map { DaemonArgs.kotlinDaemon(it, DaemonArgs.currentArgs()) }
                .orElse(project.provider { DaemonArgs.kotlinDaemon(null, DaemonArgs.currentArgs()) })
            project.tasks.withType(CompileUsingKotlinDaemon::class.java).configureEach {
                kotlinDaemonJvmArguments.set(daemonArgs)
            }
        }
    }

    fun licenseFile(project: Project): File =
        LICENSE_FILES.map(project.rootDir::resolve).firstOrNull { it.isFile } ?: project.rootDir.resolve("LICENSE")

    private fun configureJar(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val license = licenseFile(project)
        val licenseFiles = ext.jarLicense.map { if (it) listOf(license) else emptyList() }
        val modId = ctx.modId
        project.tasks.named("jar", Jar::class.java) {
            inputs.property("archivesName", modId)
            from(licenseFiles) { rename { "${it}_$modId" } }
        }
        project.tasks.named("sourcesJar", Jar::class.java) { onlySources(this) }
    }

    /**
     * Leaves resources such as assets and natives out of a sources jar. License texts stay, since they may belong to the code.
     */
    fun onlySources(jar: Jar) {
        jar.isCaseSensitive = false
        jar.include("**/*.java", "**/*.kt", "**/*license*", "**/*license*/**", "**/*notice*", "**/*copying*")
    }

    private class SystemModules(
        @get:Internal val jdkHome: Provider<String>,
        @get:Input val javaVersion: String,
    ) : CommandLineArgumentProvider {
        override fun asArguments(): List<String> = listOf("--system", jdkHome.get(), "-Xlint:-options")
    }

    private class LazyVersion(private val value: Provider<String>) {
        override fun toString(): String = value.get()
    }

    private fun registerReplacements(controller: StonecutterControllerExtension, spec: ReplacementsSpec) {
        val sets = spec.sets.get()
        controller.parameters {
            constants {
                match(
                    current.project.substringAfterLast("-"),
                    ModLoader.FABRIC.id,
                    ModLoader.ORNITHE.id,
                    ModLoader.NEOFORGE.id,
                    ModLoader.FORGE.id,
                )
                this[FORGE_LIKE] = ModLoader.ofNode(current.project)?.isForgeLike == true
            }
            if (ReplacementsSpec.LEGACY_NAMES in sets) {
                replacements.string(ModLoader.ofNode(current.project) == ModLoader.ORNITHE) {
                    LEGACY_NAMES.forEach { (from, to) -> replace(from, to) }
                }
            }
            if (spec.forgePackages.get()) {
                replacements.string(ModLoader.ofNode(current.project) == ModLoader.FORGE) {
                    ForgePackages.replacements.forEach { (from, to) -> replace(from, to) }
                }
            }
            if (ReplacementsSpec.CLASS_TWEAKER_NAMED in sets) {
                replacements.string(eval(current.version, "< 26.1")) {
                    replace("classTweaker v1 official", "classTweaker v1 named")
                }
            }
        }
    }

    const val FORGE_LIKE = "forgelike"

    private val MIN_COMPILER = JavaVersion.VERSION_21
    private val COMPILER = JavaVersion.VERSION_25

    private val LICENSE_FILES = listOf("LICENSE", "LICENSE.md", "LICENSE.txt")

    private val LEGACY_NAMES = listOf(
        "com.mojang.blaze3d.platform.InputConstants" to "org.polyfrost.oneconfig.internal.legacy.InputConstants",
    )
}
