package org.polyfrost.gradle.features

import net.fabricmc.loom.build.nesting.NestableJarGenerationTask
import net.fabricmc.loom.task.prod.ClientProductionRunTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.Dependency
import org.gradle.api.artifacts.ExternalModuleDependency
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.bundling.Zip
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.jvm.tasks.Jar
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.features.loader.ForgeLike
import org.polyfrost.gradle.features.loader.LoaderPlatforms
import org.polyfrost.gradle.features.test.ForgeProductionRunTask
import org.polyfrost.gradle.features.test.GenerateSmokeMod
import org.polyfrost.gradle.features.test.GenerateTestSources
import org.polyfrost.gradle.features.test.HeavyLoadGuard
import org.polyfrost.gradle.features.test.OrnitheProductionRunTask
import org.polyfrost.gradle.features.test.RunningClients
import org.polyfrost.gradle.features.test.TestPlatform
import org.polyfrost.gradle.features.test.TestRules
import org.polyfrost.gradle.features.test.TestSources

object TestFeature : Feature {
    override val name: String = "test"

    override val rules: List<Rule> = TestRules.all

    const val GENERATE_TESTS = "generatePolyfrostTests"
    const val GENERATE_SMOKE = "generatePolyfrostSmokeMod"
    const val SMOKE_JAR = "polyfrostSmokeJar"
    const val STRICT_MOD_JAR = "polyfrostStrictModJar"
    const val SMOKE_SOURCE_SET = "polyfrostSmoke"
    const val PROD_SMOKE = "prodSmokeTest"
    const val ORNITHE_INTERMEDIARY = "polyfrostOrnitheIntermediary"
    const val FORGE_PRODUCTION_MODS = "polyfrostForgeProductionMods"

    private const val VERIFICATION = "verification"
    private const val TEST_JVM_LIMIT = "polyfrostTestJvms"
    private const val MAX_PARALLEL_TEST_JVMS = 2
    private const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"
    private const val SMOKE_MODS = "polyfrostSmokeMods"
    private const val NEST_SMOKE_MODS = "nestPolyfrostSmokeMods"
    private const val NO_PROCESSING_LINT = "-Xlint:-processing"
    private const val FORGE_INSTALLER = "net.minecraftforge:forge"
    private const val FORGE_SMOKE_HEAP = "-Xmx2G"
    private val modConfigurations = listOf("modImplementation", "modApi", "modRuntimeOnly", "modLocalRuntime")
    private val gameAndLoaderLibraries = listOf("minecraftRuntimeLibraries", "loaderLibraries")
    private const val FABRIC_LOADER = "net.fabricmc:fabric-loader"

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val platform = TestPlatform.of(ctx.loader.id, ctx.mcVersion)
        addDependencies(project, ctx, platform)
        registerGeneratedTests(project, ext, ctx, platform != null)
        configureTestTasks(project)
        registerSmokeTests(project, ext, ctx, platform)
    }

    private fun addDependencies(project: Project, ctx: ModContext, platform: TestPlatform?) {
        val deps = project.dependencies
        deps.add("testImplementation", "org.junit.jupiter:junit-jupiter:${ctx.requireProp("deps.junit")}")
        if (platform == null) return
        deps.add("testImplementation", "net.fabricmc:fabric-loader-junit:${ctx.requireProp("deps.fabric_loader")}")
        if (platform == TestPlatform.ORNITHE) {
            deps.add("testCompileOnly", "net.ornithemc.osl-gen2:entrypoints:${ctx.requireProp("deps.osl_entrypoints")}")
        }
    }

    private fun registerGeneratedTests(
        project: Project,
        ext: PolyfrostExtension,
        ctx: ModContext,
        supported: Boolean,
    ) {
        val generated = project.layout.buildDirectory.dir("generated/polyfrost/mixinTest")
        val generate = project.tasks.register(GENERATE_TESTS, GenerateTestSources::class.java) {
            group = VERIFICATION
            description = "Writes the generated MixinTest, and the Minecraft test bootstrap for this node."
            loader.set(ctx.loader.id)
            minecraftVersion.set(ctx.mcVersion)
            mixinTest.set(ext.tests.mixinTest.map { it && supported })
            javaDir.set(generated.map { it.dir("java") })
            resourcesDir.set(generated.map { it.dir("resources") })
        }
        val sourceSets = project.extensions.getByType(SourceSetContainer::class.java)
        val test = sourceSets.getByName("test")
        test.java.srcDir(generate.flatMap { it.javaDir })
        test.resources.srcDir(generate.flatMap { it.resourcesDir })
        project.tasks.named(test.compileJavaTaskName, JavaCompile::class.java) {
            options.compilerArgumentProviders.add(CommandLineArgumentProvider { listOf(NO_PROCESSING_LINT) })
        }
        project.tasks.named(test.processResourcesTaskName, ProcessResources::class.java) {
            filesMatching(TestSources.LOG4J_CONFIG) { duplicatesStrategy = DuplicatesStrategy.EXCLUDE }
        }
        project.pluginManager.withPlugin(KOTLIN_JVM) {
            project.tasks.withType(KotlinJvmCompile::class.java).matching { it.name == "compileTestKotlin" }.configureEach {
                dependsOn(generate)
                // Kotlin adds the mod jar too, which would make the tests wait until it is packed
                friendPaths.setFrom(sourceSets.getByName("main").output.classesDirs)
            }
        }
    }

    private fun configureTestTasks(project: Project) {
        val limit = project.gradle.sharedServices.registerIfAbsent(TEST_JVM_LIMIT, TestJvmLimit::class.java) {
            maxParallelUsages.set(MAX_PARALLEL_TEST_JVMS)
        }
        project.tasks.withType(Test::class.java).configureEach {
            usesService(limit)
            testLogging {
                showStackTraces = true
                showExceptions = true
                showCauses = true
                exceptionFormat = TestExceptionFormat.FULL
            }
        }
        project.tasks.named("test", Test::class.java) {
            useJUnitPlatform()
            // the game under test writes logs/ and .fabric/ into its working directory
            val runDir = project.layout.buildDirectory.dir("polyfrost/test-run")
            workingDir(runDir)
            doFirst { runDir.get().asFile.mkdirs() }
        }
    }

    private fun registerSmokeTests(project: Project, ext: PolyfrostExtension, ctx: ModContext, platform: TestPlatform?) {
        if (ctx.loader == ModLoader.FORGE) {
            registerForgeSmoke(project, ctx, registerStrictModJar(project, ext, ctx))
            return
        }
        if (platform == null) {
            registerUnsupported(project, PROD_SMOKE, ctx)
            return
        }
        val smokeJar = registerSmokeMod(project)
        val runtimeMods = registerRuntimeMods(project)
        val intermediary = if (platform == TestPlatform.ORNITHE) ornitheIntermediary(project, ctx) else null
        registerProductionRun(
            project,
            PROD_SMOKE,
            "Launches the production mod jar in Minecraft with a smoke mod that audits every mixin, then exits.",
            ctx,
            registerStrictModJar(project, ext, ctx),
            smokeJar,
            runtimeMods,
            intermediary,
        )
    }

    private fun registerStrictModJar(project: Project, ext: PolyfrostExtension, ctx: ModContext): TaskProvider<Zip> {
        val optional = ext.modJson.optionalMixinConfigs
        val required = optional.map { MixinsFeature.configs(project).toSet() - it }
        return project.tasks.register(STRICT_MOD_JAR, Zip::class.java) {
            description = "Copies the mod jar with its mixins required again, so the smoke test fails on a missed injection."
            inputs.property("required", required)
            from(project.zipTree(LoaderPlatforms.of(ctx).modJar(project).flatMap { it.archiveFile }))
            filteringCharset = "UTF-8"
            eachFile { if (path in required.get()) filter(RequireMixinConfig::class.java) }
            archiveFileName.set("${ctx.modId}-strict.jar")
            destinationDirectory.set(project.layout.buildDirectory.dir("polyfrost/smoke"))
        }
    }

    private fun registerUnsupported(project: Project, name: String, ctx: ModContext) {
        val message = TestPlatform.unsupportedSmoke(name, ctx.loader.id, ctx.mcVersion)
        project.tasks.register(name) {
            group = VERIFICATION
            description = "Not available on ${ctx.loader.displayName} yet."
            doLast { throw GradleException(message) }
        }
    }

    private fun registerForgeSmoke(project: Project, ctx: ModContext, modJar: TaskProvider<Zip>) {
        val smokeJar = registerSmokeMod(project, forge = true)
        val runtimeMods = project.configurations.create(FORGE_PRODUCTION_MODS) {
            isCanBeConsumed = false
            isCanBeResolved = true
            isTransitive = false
            description = "The mods the Forge production smoke test runs, as published rather than remapped for development."
            dependencies.addAllLater(project.provider { runtimeModCopies(project, transitive = false) })
        }
        val minecraft = ForgeLike.minecraftVersion(ctx)
        val forge = ctx.requireProp("deps.forge")
        val installer = project.configurations.detachedConfiguration(
            project.dependencies.create("$FORGE_INSTALLER:$minecraft-$forge:installer"),
        ).apply { isTransitive = false }
        val toolchains = project.extensions.getByType(JavaToolchainService::class.java)
        val cacheDir = project.gradle.gradleUserHomeDir.resolve("caches")
        val ci = project.providers.environmentVariable("CI").map(String::toBoolean).orElse(false)
        val force = PolyProperties.provider(project, RunningClients.FORCE_PROPERTY).map(String::toBoolean).orElse(false)
        val forceKey = PolyProperties.key(project, RunningClients.FORCE_PROPERTY)
        project.tasks.register(PROD_SMOKE, ForgeProductionRunTask::class.java) {
            group = VERIFICATION
            description = "Installs Forge $minecraft-$forge, launches the reobfuscated mod jar in it with a smoke mod that audits every mixin, then exits."
            this.installer.from(installer)
            mods.from(modJar, smokeJar, runtimeMods)
            minecraftVersion.set(minecraft)
            forgeVersion.set(forge)
            modId.set(ctx.modId)
            jvmArgs.set(listOf(FORGE_SMOKE_HEAP))
            installDir.set(cacheDir.resolve("polyfrost/forge-client/$minecraft-$forge"))
            sharedAssetsDir.set(cacheDir.resolve("neoformruntime/assets"))
            runDir.set(project.layout.buildDirectory.dir("polyfrost/$PROD_SMOKE/run"))
            javaLauncher.set(toolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(ctx.requiredJava.majorVersion)) })
            doFirst(HeavyLoadGuard(ci, force, forceKey))
        }
    }

    private fun registerSmokeMod(project: Project, forge: Boolean = false): TaskProvider<Jar> {
        val generated = project.layout.buildDirectory.dir("generated/polyfrost/smoke")
        val generate = project.tasks.register(GENERATE_SMOKE, GenerateSmokeMod::class.java) {
            description = "Writes the sources of the smoke mod that prodSmokeTest runs alongside this mod."
            this.forge.set(forge)
            javaDir.set(generated.map { it.dir("java") })
            resourcesDir.set(generated.map { it.dir("resources") })
        }
        val sourceSets = project.extensions.getByType(SourceSetContainer::class.java)
        val main = sourceSets.getByName("main")
        val smoke = sourceSets.create(SMOKE_SOURCE_SET) {
            java.srcDir(generate.flatMap { it.javaDir })
            resources.srcDir(generate.flatMap { it.resourcesDir })
            compileClasspath = main.compileClasspath
        }
        project.tasks.named(smoke.compileJavaTaskName, JavaCompile::class.java) {
            options.compilerArgumentProviders.add(CommandLineArgumentProvider { listOf(NO_PROCESSING_LINT) })
        }
        return project.tasks.register(SMOKE_JAR, Jar::class.java) {
            description = "Packs the smoke mod that prodSmokeTest adds to the game."
            from(smoke.output)
            archiveFileName.set("${TestSources.SMOKE_MOD_ID}.jar")
            destinationDirectory.set(project.layout.buildDirectory.dir("polyfrost/smoke"))
        }
    }

    // a release jar nests its libraries, so the smoke run gets the same: mods as published, plain libraries with a generated fabric.mod.json
    private fun registerRuntimeMods(project: Project): TaskProvider<NestableJarGenerationTask> {
        val mods = project.configurations.create(SMOKE_MODS) {
            isCanBeConsumed = false
            isCanBeResolved = true
            description = "The mods prodSmokeTest runs, as published, with everything they depend on."
            dependencies.addAllLater(project.provider { runtimeModCopies(project, transitive = true) })
        }
        return project.tasks.register(NEST_SMOKE_MODS, NestableJarGenerationTask::class.java) {
            description = "Turns the libraries prodSmokeTest needs into mods, as include does for a release jar."
            from(mods)
            outputDirectory.set(project.layout.buildDirectory.dir("polyfrost/smoke-mods"))
            uncompressNestedJars.set(false)
        }
    }

    internal fun runtimeModCopies(project: Project, transitive: Boolean): List<Dependency> {
        // the game and Fabric Loader already bring these, so the smoke run must not add them as mods
        val provided = (gameAndLoaderLibraries.mapNotNull(project.configurations::findByName).flatMap { it.dependencies } +
            project.dependencies.create(FABRIC_LOADER))
            .filterIsInstance<ExternalModuleDependency>()
            .map { it.group to it.name }
            .distinct()
        return modConfigurations
            .mapNotNull(project.configurations::findByName)
            .flatMap { it.dependencies }
            .filterIsInstance<ExternalModuleDependency>()
            .filterNot { (it.group to it.name) in provided }
            .distinctBy { "${it.group}:${it.name}" }
            .map { dependency ->
                dependency.copy().apply {
                    isTransitive = transitive && dependency.isTransitive
                    if (transitive) provided.forEach { (group, name) -> exclude(mapOf("group" to group, "module" to name)) }
                }
            }
    }

    private fun ornitheIntermediary(project: Project, ctx: ModContext): Configuration =
        project.configurations.create(ORNITHE_INTERMEDIARY) {
            isCanBeConsumed = false
            isCanBeResolved = true
            isTransitive = false
            description = "The Calamus intermediary mappings Fabric Loader needs to run the Ornithe production jar."
            dependencies.add(project.dependencies.create("net.ornithemc:calamus-intermediary-gen2:${ctx.mcVersion}:v2"))
        }

    private fun registerProductionRun(
        project: Project,
        name: String,
        description: String,
        ctx: ModContext,
        modJar: TaskProvider<Zip>,
        smokeJar: TaskProvider<Jar>,
        runtimeMods: TaskProvider<NestableJarGenerationTask>,
        intermediary: Configuration?,
    ) {
        val ci = project.providers.environmentVariable("CI").map(String::toBoolean).orElse(false)
        val force = PolyProperties.provider(project, RunningClients.FORCE_PROPERTY).map(String::toBoolean).orElse(false)
        val forceKey = PolyProperties.key(project, RunningClients.FORCE_PROPERTY)
        val runDirectory = project.layout.buildDirectory.dir("polyfrost/$name/run")
        val configure: ClientProductionRunTask.() -> Unit = {
            group = VERIFICATION
            this.description = description
            // replaces the released jar, which Loom adds itself
            mods.setFrom(modJar, smokeJar, runtimeMods.flatMap { it.outputDirectory }.map { it.asFileTree })
            runDir.set(runDirectory)
            // Fabric Loader otherwise shows a crash in a window and waits for someone to close it
            jvmArgs.add("-Dfabric.noGui=true")
            doFirst(HeavyLoadGuard(ci, force, forceKey))
        }
        if (intermediary == null) {
            project.tasks.register(name, ClientProductionRunTask::class.java) { configure(this) }
            return
        }
        project.tasks.register(name, OrnitheProductionRunTask::class.java) {
            configure(this)
            this.intermediary.from(intermediary)
            // what Ornithe's launcher profile sets: intermediary names move classes out of the one package they shared
            jvmArgs.addAll("-Dfabric.fixPackageAccess=true", "-Dfabric.gameVersion=${ctx.mcVersion}")
            programArgs.addAll("--accessToken", "0", "--version", ctx.mcVersion)
        }
    }
}

abstract class TestJvmLimit : BuildService<BuildServiceParameters.None>
