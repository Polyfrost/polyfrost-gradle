package org.polyfrost.gradle.features.validation

import java.io.File
import java.net.URLClassLoader
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.ProblemReports
import org.polyfrost.gradle.features.lifecycle.Problem as LifecycleProblem

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidationTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resources: ConfigurableFileCollection

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @get:OutputFile
    abstract val problemReport: RegularFileProperty

    protected abstract fun problems(): List<Problem>

    protected fun resourceRoot(): File = resources.files.first()

    protected fun resource(path: String): File = resourceRoot().resolve(path)

    protected fun resourcePath(path: String): String = "src/main/resources/$path"

    protected fun resourceFiles(): Sequence<Pair<String, File>> {
        val root = resourceRoot()
        if (!root.isDirectory) return emptySequence()
        return root.walkTopDown().filter { it.isFile }.sortedBy { it.path }
            .map { it.relativeTo(root).invariantSeparatorsPath to it }
    }

    protected fun jsonStrings(path: String, file: File): List<StringConstant> {
        val value = try {
            StrictJson.parse(file.readText(Charsets.UTF_8)).value
        } catch (_: JsonSyntaxException) {
            return emptyList()
        }
        val out = mutableListOf<StringConstant>()
        fun walk(node: Any?) {
            when (node) {
                is String -> out += StringConstant(node, path, null)
                is Map<*, *> -> node.values.forEach(::walk)
                is List<*> -> node.forEach(::walk)
            }
        }
        walk(value)
        return out
    }

    protected fun sourcePath(relative: String): String {
        val root = rootDir.get().asFile
        for (dir in listOf("src/main/java", "src/main/kotlin")) {
            if (root.resolve("$dir/$relative").isFile) return "$dir/$relative"
        }
        return relative
    }

    @TaskAction
    fun validate() {
        val problems = problems()
        val lines = problems.map { it.format() }
        report.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"))
        }
        ProblemReports.write(
            problemReport.get().asFile,
            problems.map { LifecycleProblem(it.file, it.line ?: 0, it.rule.tool, it.rule.id, it.severity, it.message, it.fix) },
        )
        problems.filter { it.severity == Severity.WARNING }.forEach { logger.warn("warning: ${it.format()}") }
        val errors = problems.filter { it.severity == Severity.ERROR }
        if (errors.isNotEmpty()) {
            throw GradleException(
                "$path found ${errors.size} problem${if (errors.size == 1) "" else "s"}:\n" +
                    errors.joinToString("\n") { it.format() },
            )
        }
    }

    protected fun modJsonDocument(): JsonDocument? {
        val file = resource(MOD_JSON)
        if (!file.isFile) return null
        return try {
            StrictJson.parse(file.readText(Charsets.UTF_8))
        } catch (_: JsonSyntaxException) {
            null
        }
    }

    companion object {
        const val MOD_JSON = "fabric.mod.json"
    }
}

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidateJsonResources : ValidationTask() {
    override fun problems(): List<Problem> {
        val mixinConfigs = modJsonDocument()?.let { MixinConfigChecks.configsOf(it.value) }.orEmpty().toSet()
        return resourceFiles()
            .filter { (path, _) -> JsonResourceChecks.isJsonResource(path) }
            .flatMap { (path, file) -> JsonResourceChecks.check(resourcePath(path), file.readText(Charsets.UTF_8), path in mixinConfigs) }
            .toList()
    }
}

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidateMixinConfigs : ValidationTask() {
    @get:Input
    abstract val requiredJava: Property<Int>

    @get:Input
    abstract val optionalConfigs: SetProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceConfigs: ConfigurableFileCollection

    @get:Input
    abstract val ownConfigs: ListProperty<String>

    override fun problems(): List<Problem> {
        val doc = modJsonDocument() ?: return emptyList()
        val optional = optionalConfigs.get()
        val sources = sourceConfigs.files.associateBy { it.name }
        // the mod may load some of its configs from code
        return (MixinConfigChecks.configsOf(doc.value) + ownConfigs.get()).distinct().flatMap { name ->
            val file = resource(name)
            val listed = sources[name]?.let { MixinConfigChecks.listed(resourcePath(name), it.readText(Charsets.UTF_8)) }.orEmpty()
            if (!file.isFile) {
                listed
            } else {
                MixinConfigChecks.check(resourcePath(name), file.readText(Charsets.UTF_8), requiredJava.get(), name in optional) + listed
            }
        }
    }
}

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidateMixins : ValidationTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:Classpath
    abstract val compileClasspath: ConfigurableFileCollection

    override fun problems(): List<Problem> {
        val doc = modJsonDocument() ?: return emptyList()
        val index = ClassScanner.scan(classes.files)
        val registered = MixinListingChecks.registeredConfigs(resourceFiles().map { it.first }.asIterable(), index) { resource(it).readText(Charsets.UTF_8) }
        val configs = (MixinConfigChecks.configsOf(doc.value) + registered).distinct().mapNotNull { name ->
            val file = resource(name)
            if (!file.isFile) return@mapNotNull null
            val parsed = try {
                StrictJson.parse(file.readText(Charsets.UTF_8), allowComments = true)
            } catch (_: JsonSyntaxException) {
                return@mapNotNull null
            }
            LoadedMixinConfig(resourcePath(name), parsed)
        }
        val targets = URLClassLoader((classes + compileClasspath).map { it.toURI().toURL() }.toTypedArray(), null).use { MixinTargetChecks.check(index, it::getResourceAsStream) }
        return (MixinListingChecks.check(configs, index) + MixinInitialiserChecks.check(index) + targets).map {
            if (it.rule == ValidationRules.mixinMissingClass) it else it.copy(file = sourcePath(it.file))
        }
    }
}

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidateModJson : ValidationTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val modVersion: Property<String>

    @get:Input
    abstract val compiledVersions: MapProperty<String, String>

    @get:Input
    abstract val checkEntrypoints: Property<Boolean>

    @get:Input
    abstract val kotlin: Property<Boolean>

    @get:Input
    abstract val advertisedVersions: ListProperty<String>

    init {
        checkEntrypoints.convention(true)
        kotlin.convention(false)
    }

    override fun problems(): List<Problem> {
        val file = resource(MOD_JSON)
        if (!file.isFile) {
            return listOf(
                Problem(
                    ValidationRules.modJsonFields,
                    resourcePath(MOD_JSON),
                    null,
                    "The processed resources have no fabric.mod.json, so Fabric Loader cannot load this mod.",
                    "Add src/main/resources/fabric.mod.json.",
                ),
            )
        }
        val index = ClassScanner.scan(classes.files)
        return ModJsonChecks.check(
            ModJsonInput(
                resourcePath(MOD_JSON),
                file.readText(Charsets.UTF_8),
                modId.get(),
                modVersion.get(),
                { resource(it).isFile },
                index::hasClass,
                compiledVersions.get(),
                kotlin.get(),
                advertisedVersions.get(),
            ),
        ).filter { checkEntrypoints.get() || it.rule != ValidationRules.modJsonEntrypoint }
    }
}

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidateShaders : ValidationTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:Input
    abstract val requireLocations: Property<Boolean>

    override fun problems(): List<Problem> {
        val all = resourceFiles().toList()
        val shaders = all.filter { (path, _) -> ShaderChecks.isShader(path) }.map { (path, file) -> path to file.readText(Charsets.UTF_8) }
        val versions = shaders.flatMap { (path, text) -> ShaderChecks.version(resourcePath(path), text) }
        if (!requireLocations.get()) return versions
        val strings = ClassScanner.scan(classes.files).strings.map { it.value } +
            all.filter { (path, _) -> JsonResourceChecks.isJsonResource(path) }.flatMap { (path, file) -> jsonStrings(path, file) }.map { it.value }
        val names = strings.map(ShaderChecks::baseName).toSet()
        return versions + shaders.filter { (path, _) -> ShaderChecks.isUsed(path, names) }.flatMap { (path, text) -> ShaderChecks.locations(resourcePath(path), text) }
    }
}

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidateLang : ValidationTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val ignoredKeys: SetProperty<String>

    override fun problems(): List<Problem> {
        val langDir = "assets/${modId.get()}/lang/"
        val all = resourceFiles().toList()
        val langFiles = all.filter { (path, _) -> path.startsWith(langDir) && path.endsWith(".json") && '/' !in path.removePrefix(langDir) }
            .map { (path, file) -> LangFile(resourcePath(path), file.readText(Charsets.UTF_8)) }
        val resourceStrings = all.filter { (path, _) -> JsonResourceChecks.isJsonResource(path) && !path.startsWith(langDir) }
            .flatMap { (path, file) -> jsonStrings(resourcePath(path), file) }
        val classStrings = ClassScanner.scan(classes.files).strings.map { it.copy(source = sourcePath(it.source)) }
        return LangChecks.check(modId.get(), langFiles, classStrings, resourceStrings, ignoredKeys.get())
    }
}
