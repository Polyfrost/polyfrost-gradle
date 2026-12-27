package org.polyfrost.gradle.features.quality

import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.ProblemReports

/**
 * Checks the compiled code of Java and Kotlin alike, against the Minecraft version it was compiled for.
 */
@CacheableTask
abstract class CodeCheckTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Classpath
    abstract val libraries: ConfigurableFileCollection

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Input
    abstract val warnOnly: Property<Boolean>

    @get:OutputFile
    abstract val summary: RegularFileProperty

    @get:OutputFile
    abstract val problems: RegularFileProperty

    @TaskAction
    fun check() {
        val files = sources.files.sorted().mapNotNull { file -> SourceLanguage.of(file)?.let { CodeSource(path(file), file.readText(Charsets.UTF_8), it) } }
        val types = classes.files.flatMap { root ->
            root.walkTopDown().filter { it.extension == "class" }.sorted().map { it.inputStream().use(::read) }
        }
        val found = CodeChecks.run(types, files, GameClasses.read(libraries.files))
        ProblemReports.write(problems.get().asFile, found)
        val lines = found.map { "${it.path}:${it.line}: [${it.tool}:${it.rule}] ${it.message} -> ${it.fix}" }
        summary.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"), Charsets.UTF_8)
        }
        report(lines, warnOnly.get(), "code problem(s)")
    }

    private fun path(file: File): String {
        val path = file.relativeTo(rootDir.get().asFile).invariantSeparatorsPath
        return if (STONECUTTER_OUTPUT in path) "src/${path.substringAfter(STONECUTTER_OUTPUT)}" else path
    }

    private companion object {
        const val STONECUTTER_OUTPUT = "/build/generated/stonecutter/"
    }
}

private fun read(input: InputStream): ClassNode = ClassNode().also { ClassReader(input).accept(it, 0) }

class CodeSource(val path: String, val text: String, val language: SourceLanguage)

/**
 * The classes of the compile classpath that say what Minecraft and LWJGL offer. Both parts are empty outside of mods.
 */
class GameClasses(val renderer: List<ClassNode>, val input: Map<String, ClassNode>) {
    companion object {
        private const val RENDERER_MARKER = "com/mojang/blaze3d/systems/RenderSystem.class"

        fun read(libraries: Iterable<File>): GameClasses {
            val renderer = mutableListOf<ClassNode>()
            val input = mutableMapOf<String, ClassNode>()
            for (file in libraries.filter { it.isFile && it.extension == "jar" }) ZipFile(file).use { jar ->
                for (name in InputConstantChecks.sources + InputConstantChecks.INPUT_CONSTANTS) {
                    jar.getEntry("$name.class")?.let { entry -> input[name] = jar.getInputStream(entry).use(::read) }
                }
                if (jar.getEntry(RENDERER_MARKER) == null) return@use
                jar.entries().asSequence().filter { it.name.endsWith(".class") && GraphicsCalls.isRenderer(it.name) }
                    .mapTo(renderer) { entry -> jar.getInputStream(entry).use(::read) }
            }
            return GameClasses(renderer, input)
        }
    }
}

object CodeChecks {
    private const val GENERATED = "build/generated/"
    private val packageName = Regex("""(?m)^\s*package\s+([\w.`]+)""")
    private val order = compareBy<Problem>({ it.path }, { it.line })

    fun run(types: List<ClassNode>, sources: List<CodeSource>, game: GameClasses): List<Problem> {
        val byClass = sources.associateBy { source -> packagePath(source.text) + source.path.substringAfterLast('/') }
        val wrappers = GraphicsCalls.wrappers(game.renderer)
        val threads = ThreadChecks.plainThreads(types)
        val inClasses = types.flatMap { type ->
            val pkg = type.name.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            val file = pkg + (type.sourceFile ?: "${type.name.substringAfterLast('/').substringBefore('$')}.java")
            val source = byClass[file]
            val lines = source?.text?.lineSequence()?.count() ?: Int.MAX_VALUE
            (ThreadChecks.find(type, threads, lines) + GraphicsCalls.find(type, wrappers, lines)).map { Located(source, file, it) }
        }
        val constants = game.input[InputConstantChecks.INPUT_CONSTANTS]?.let { own ->
            InputConstantChecks.replacements(own, game.input.filterKeys(InputConstantChecks.sources::contains).values)
        }.orEmpty()
        val inSources = if (constants.isEmpty()) {
            emptyList()
        } else {
            sources.flatMap { source -> InputConstantChecks.find(source.text, source.language, constants).map { Located(source, source.path, it) } }
        }
        val suppressed = hashMapOf<Pair<CodeSource, String>, List<IntRange>>()
        return (inClasses + inSources).filterNot { (source, _, finding) ->
            source != null && (GENERATED in source.path ||
                suppressed.getOrPut(source to finding.rule) { Suppressions.lines(source.text, source.language, finding.rule) }.any { finding.line in it })
        }.map { (source, file, finding) ->
            Problem(source?.path ?: file, finding.line, QualityRules.POLYFROST, finding.rule, Severity.ERROR, finding.message, finding.fix)
        }.distinct().sortedWith(order)
    }

    private data class Located(val source: CodeSource?, val file: String, val finding: CodeFinding)

    private fun packagePath(text: String): String {
        val name = packageName.find(text)?.groupValues?.get(1) ?: return ""
        return "${name.replace("`", "").replace('.', '/')}/"
    }
}
