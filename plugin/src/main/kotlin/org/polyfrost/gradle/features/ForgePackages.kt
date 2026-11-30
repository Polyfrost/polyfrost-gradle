package org.polyfrost.gradle.features

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.ProblemReports

object ForgePackages {
    const val RULE = "core.forge-packages"
    const val TASK = "polyfrostForgePackages"

    val replacements: List<Pair<String, String>> = listOf(
        "net.neoforged.neoforge.common.NeoForge" to "net.minecraftforge.common.MinecraftForge",
        "net.neoforged.neoforge." to "net.minecraftforge.",
        "net.neoforged.fml." to "net.minecraftforge.fml.",
        "net.neoforged.bus.api." to "net.minecraftforge.eventbus.api.",
        "NeoForge.EVENT_BUS" to "MinecraftForge.EVENT_BUS",
    )

    private val forgeName = Regex("""net\.minecraftforge\.[\w.]*\w|(?<![\w.])MinecraftForge\.EVENT_BUS\b""")

    data class Finding(val line: Int, val name: String) {
        val neoForgeName: String get() = toNeoForge(name)
    }

    fun toNeoForge(name: String): String {
        val (neo, forge) = replacements.filter { name.startsWith(it.second) }.maxByOrNull { it.second.length } ?: return name
        return neo + name.removePrefix(forge)
    }

    fun find(text: String): List<Finding> = text.lineSequence().flatMapIndexed { index, line ->
        forgeName.findAll(line).map { Finding(index + 1, it.value) }
    }.toList()
}

@CacheableTask
abstract class ForgePackagesCheckTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val rootDir: DirectoryProperty

    @get:Input
    abstract val rewriteOn: Property<Boolean>

    @get:Input
    abstract val activeIsForge: Property<Boolean>

    @get:OutputFile
    abstract val summary: RegularFileProperty

    @get:OutputFile
    abstract val problems: RegularFileProperty

    @TaskAction
    fun check() {
        val root = rootDir.get().asFile
        val found = if (!rewriteOn.get() || activeIsForge.get()) {
            emptyList()
        } else {
            sources.files.sorted().flatMap { file ->
                val path = file.relativeTo(root).invariantSeparatorsPath
                ForgePackages.find(file.readText(Charsets.UTF_8)).map {
                    Problem(
                        path,
                        it.line,
                        "polyfrost",
                        ForgePackages.RULE,
                        Severity.ERROR,
                        "${it.name} is a Forge name.",
                        "Write ${it.neoForgeName}; Forge nodes get ${it.name} from it.",
                    )
                }
            }
        }
        ProblemReports.write(problems.get().asFile, found)
        val lines = found.map { "${it.path}:${it.line}: [${it.tool}:${it.rule}] ${it.message} -> ${it.fix}" }
        summary.get().asFile.apply {
            parentFile.mkdirs()
            writeText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n"), Charsets.UTF_8)
        }
        if (lines.isNotEmpty()) {
            throw GradleException(
                "Found ${lines.size} Forge name(s) in the shared sources. replacements { forgePackages() } rewrites NeoForge names " +
                    "into Forge ones on Forge nodes and back again when you switch away, so a Forge name written by hand would " +
                    "come back as a NeoForge name. Write the NeoForge name, or turn the rewrite off with " +
                    "replacements { forgePackages(false) } in stonecutter.gradle.kts.\n${lines.joinToString("\n")}",
            )
        }
    }
}
