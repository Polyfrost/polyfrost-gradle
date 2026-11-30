package org.polyfrost.gradle.features.loader

import com.google.gson.JsonParser
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

class SrgNames(private val fields: Map<String, String>, private val methods: Map<String, String>) {
    fun field(owner: String, name: String): String? = fields["$owner.$name"]

    fun method(owner: String, name: String, descriptor: String): String? = methods["$owner.$name$descriptor"]

    companion object {
        private val primitives = mapOf(
            "void" to "V", "boolean" to "Z", "byte" to "B", "char" to "C",
            "short" to "S", "int" to "I", "long" to "J", "float" to "F", "double" to "D",
        )
        private val classDescriptor = Regex("L([^;]+);")

        fun compose(mojang: String, tsrg: String): SrgNames {
            val namedToObf = HashMap<String, String>()
            val mojangFields = ArrayList<Triple<String, String, String>>()
            val mojangMethods = ArrayList<MojangMethod>()
            var owner: String? = null
            for (raw in mojang.lineSequence()) {
                if (raw.isBlank() || raw.startsWith("#")) continue
                if (!raw.startsWith(" ")) {
                    val (named, obf) = raw.removeSuffix(":").split(" -> ")
                    owner = named.replace('.', '/')
                    namedToObf[owner] = obf.replace('.', '/')
                    continue
                }
                val current = owner ?: continue
                val (left, obf) = raw.trim().split(" -> ")
                val signature = left.substringAfterLast(':')
                if ('(' in signature) {
                    val returnType = signature.substringBefore(' ')
                    val name = signature.substringAfter(' ').substringBefore('(')
                    val args = signature.substringAfter('(').substringBefore(')').split(',').filter(String::isNotEmpty)
                    mojangMethods += MojangMethod(current, name, "(${args.joinToString("") { descriptor(it) }})${descriptor(returnType)}", obf)
                } else {
                    mojangFields += Triple(current, signature.substringAfter(' '), obf)
                }
            }

            val srgFields = HashMap<String, String>()
            val srgMethods = HashMap<String, String>()
            var obfOwner: String? = null
            for (raw in tsrg.lineSequence()) {
                if (raw.isBlank() || raw.startsWith("tsrg2") || raw.startsWith("\t\t")) continue
                val parts = raw.trim().split(' ')
                if (!raw.startsWith("\t")) {
                    obfOwner = parts[0]
                    continue
                }
                val current = obfOwner ?: continue
                when {
                    parts.size >= 3 && parts[1].startsWith("(") -> srgMethods["$current.${parts[0]}${parts[1]}"] = parts[2]
                    parts.size >= 2 -> srgFields["$current.${parts[0]}"] = parts[1]
                }
            }

            val fields = HashMap<String, String>()
            mojangFields.forEach { (named, name, obf) ->
                val obfClass = namedToObf[named] ?: return@forEach
                srgFields["$obfClass.$obf"]?.let { fields["$named.$name"] = it }
            }
            val methods = HashMap<String, String>()
            mojangMethods.forEach { method ->
                val obfClass = namedToObf[method.owner] ?: return@forEach
                val obfDescriptor = classDescriptor.replace(method.descriptor) { "L${namedToObf[it.groupValues[1]] ?: it.groupValues[1]};" }
                srgMethods["$obfClass.${method.obf}$obfDescriptor"]?.let { methods["${method.owner}.${method.name}${method.descriptor}"] = it }
            }
            return SrgNames(fields, methods)
        }

        private fun descriptor(type: String): String {
            val dims = type.count { it == '[' }
            val base = type.removeSuffix("[]".repeat(dims))
            return "[".repeat(dims) + (primitives[base] ?: "L${base.replace('.', '/')};")
        }

        private data class MojangMethod(val owner: String, val name: String, val descriptor: String, val obf: String)
    }
}

object SrgAccessTransformers {
    data class Result(val text: String, val missing: List<String>)

    fun remap(named: String, names: SrgNames): Result {
        val missing = mutableListOf<String>()
        val lines = named.lineSequence().filter(String::isNotBlank).map { line ->
            val parts = line.trim().split(' ')
            if (parts.size < 3) return@map line
            val owner = parts[1].replace('.', '/')
            val member = parts[2]
            val srg = if ('(' in member) {
                names.method(owner, member.substringBefore('('), member.substring(member.indexOf('(')))?.let { it + member.substring(member.indexOf('(')) }
            } else {
                names.field(owner, member)
            }
            if (srg == null) {
                missing += line
                line
            } else {
                "${parts[0]} ${parts[1]} $srg"
            }
        }.toList()
        return Result(if (lines.isEmpty()) "" else lines.joinToString("\n", postfix = "\n"), missing)
    }
}

@CacheableTask
abstract class GenerateSrgAccessTransformer : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val input: RegularFileProperty

    @get:Input
    abstract val minecraftVersion: Property<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mcpConfig: ConfigurableFileCollection

    @get:Internal
    abstract val mojangMappings: RegularFileProperty

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun generate() {
        val tsrg = ZipFile(mcpConfig.singleFile).use { zip ->
            val entry = zip.getEntry(JOINED_TSRG) ?: throw GradleException("${mcpConfig.singleFile.name} has no $JOINED_TSRG.")
            zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val names = SrgNames.compose(mojang(), tsrg)
        val result = SrgAccessTransformers.remap(input.get().asFile.readText(Charsets.UTF_8), names)
        if (result.missing.isNotEmpty()) {
            throw GradleException(
                "[polyfrost:${ForgeLike.AT_RULE}] Forge ${minecraftVersion.get()} reads access transformers with SRG names, and these " +
                    "entries from the class tweaker have no SRG name in the Minecraft ${minecraftVersion.get()} mappings:\n" +
                    result.missing.joinToString("\n") { "  $it" } +
                    "\nCheck the names and descriptors in the class tweaker, or keep these entries out of Forge with a Stonecutter condition.",
            )
        }
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(result.text, Charsets.UTF_8)
        }
    }

    private fun mojang(): String {
        val file = mojangMappings.get().asFile
        if (file.isFile) return file.readText(Charsets.UTF_8)
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL).build()
        fun get(url: String): String {
            val response = client.send(HttpRequest.newBuilder(URI(url)).timeout(Duration.ofMinutes(2)).build(), HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() != 200) throw GradleException("Downloading $url for the Forge access transformer failed with HTTP ${response.statusCode()}.")
            return response.body()
        }
        val version = minecraftVersion.get()
        val manifest = JsonParser.parseString(get(MANIFEST)).asJsonObject
        val entry = manifest.getAsJsonArray("versions").map { it.asJsonObject }.firstOrNull { it["id"].asString == version }
            ?: throw GradleException("Mojang's version manifest has no Minecraft $version.")
        val url = JsonParser.parseString(get(entry["url"].asString)).asJsonObject
            .getAsJsonObject("downloads").getAsJsonObject("client_mappings")["url"].asString
        val text = get(url)
        val temp = File(file.parentFile, "${file.name}.tmp")
        file.parentFile.mkdirs()
        temp.writeText(text, Charsets.UTF_8)
        if (!temp.renameTo(file)) temp.delete()
        return text
    }

    companion object {
        const val JOINED_TSRG = "config/joined.tsrg"
        const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    }
}
