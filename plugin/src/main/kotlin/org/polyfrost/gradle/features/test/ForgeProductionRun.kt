package org.polyfrost.gradle.features.test

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.time.Duration
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.logging.Logger
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

data class LauncherLibrary(val path: String, val url: String?, val sha1: String?)

object LauncherJson {
    private val placeholder = Regex("""\$\{([A-Za-z_]+)}""")

    fun osName(property: String = System.getProperty("os.name")): String = when {
        property.startsWith("Windows", ignoreCase = true) -> "windows"
        property.startsWith("Mac", ignoreCase = true) -> "osx"
        else -> "linux"
    }

    fun is32Bit(arch: String = System.getProperty("os.arch")): Boolean = arch in setOf("x86", "i386", "i686")

    fun allowed(rules: JsonArray?, os: String, x86: Boolean): Boolean {
        if (rules == null) return true
        var allow = false
        for (element in rules) {
            val rule = element.asJsonObject
            if (rule.has("features")) return false
            val target = rule.getAsJsonObject("os")
            val matches = target == null ||
                ((!target.has("name") || target["name"].asString == os) && (!target.has("arch") || (target["arch"].asString == "x86") == x86))
            if (matches) allow = rule["action"].asString == "allow"
        }
        return allow
    }

    fun libraries(version: JsonObject, os: String, x86: Boolean): List<LauncherLibrary> =
        version.getAsJsonArray("libraries")?.mapNotNull { element ->
            val library = element.asJsonObject
            if (!allowed(library.getAsJsonArray("rules"), os, x86)) return@mapNotNull null
            val artifact = library.getAsJsonObject("downloads")?.getAsJsonObject("artifact")
            if (artifact != null) {
                LauncherLibrary(artifact["path"].asString, artifact["url"]?.asString?.takeIf(String::isNotEmpty), artifact["sha1"]?.asString)
            } else {
                LauncherLibrary(mavenPath(library["name"].asString), null, null)
            }
        }.orEmpty()

    fun arguments(version: JsonObject, kind: String, os: String, x86: Boolean): List<String> =
        version.getAsJsonObject("arguments")?.getAsJsonArray(kind)?.flatMap { element ->
            when {
                element.isJsonPrimitive -> listOf(element.asString)
                !allowed(element.asJsonObject.getAsJsonArray("rules"), os, x86) -> emptyList()
                else -> element.asJsonObject["value"].let { value -> if (value.isJsonArray) value.asJsonArray.map { it.asString } else listOf(value.asString) }
            }
        }.orEmpty()

    fun substitute(argument: String, values: Map<String, String>): String =
        placeholder.replace(argument) { match -> values[match.groupValues[1]] ?: match.value }

    fun mavenPath(name: String): String {
        val extension = name.substringAfter('@', "jar")
        val parts = name.substringBefore('@').split(':')
        val (group, artifact, version) = parts
        val classifier = parts.getOrNull(3)?.let { "-$it" }.orEmpty()
        return "${group.replace('.', '/')}/$artifact/$version/$artifact-$version$classifier.$extension"
    }
}

class ForgeClient(val dir: File, val minecraft: String, val forge: String) {
    val id: String = "$minecraft-forge-$forge"
    private val os = LauncherJson.osName()
    private val x86 = LauncherJson.is32Bit()
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL).build()

    fun versionJson(version: String): File = dir.resolve("versions/$version/$version.json")

    fun install(installer: File, java: File, exec: ExecOperations, logger: Logger) {
        dir.mkdirs()
        FileChannel.open(dir.resolve(".lock").toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE).use { channel ->
            channel.lock().use {
                if (!versionJson(id).isFile) runInstaller(installer, java, exec, logger)
                if (!versionJson(minecraft).isFile) downloadVanillaJson()
                libraries().filterNot { dir.resolve("libraries/${it.path}").isFile }.forEach(::downloadLibrary)
                val jar = dir.resolve("versions/$id/$id.jar")
                if (!jar.isFile) dir.resolve("versions/$minecraft/$minecraft.jar").copyTo(jar)
            }
        }
    }

    fun assetIndex(): String = parse(versionJson(minecraft)).getAsJsonObject("assetIndex")["id"].asString

    fun ensureAssetIndex(assets: File) {
        val index = assets.resolve("indexes/${assetIndex()}.json")
        if (index.isFile) return
        val url = parse(versionJson(minecraft)).getAsJsonObject("assetIndex")["url"].asString
        writeAtomically(index, download(url))
    }

    fun command(runDir: File, assets: File, extraJvm: List<String>): List<String> {
        val forgeJson = parse(versionJson(id))
        val vanilla = parse(versionJson(minecraft))
        val classpath = (libraries().map { dir.resolve("libraries/${it.path}") } + dir.resolve("versions/$id/$id.jar"))
            .distinct()
            .joinToString(File.pathSeparator) { it.absolutePath }
        val values = mapOf(
            "natives_directory" to runDir.resolve("natives").absolutePath,
            "launcher_name" to "polyfrost-gradle",
            "launcher_version" to "1",
            "classpath" to classpath,
            "classpath_separator" to File.pathSeparator,
            "library_directory" to dir.resolve("libraries").absolutePath,
            "version_name" to id,
            "auth_player_name" to "PolyfrostSmoke",
            "game_directory" to runDir.absolutePath,
            "assets_root" to assets.absolutePath,
            "assets_index_name" to assetIndex(),
            "auth_uuid" to "00000000000000000000000000000000",
            "auth_access_token" to "0",
            "clientid" to "0",
            "auth_xuid" to "0",
            "user_type" to "legacy",
            "version_type" to "release",
        )
        fun args(kind: String) = (LauncherJson.arguments(vanilla, kind, os, x86) + LauncherJson.arguments(forgeJson, kind, os, x86))
            .map { LauncherJson.substitute(it, values) }
        return args("jvm") + extraJvm + forgeJson["mainClass"].asString + args("game")
    }

    private fun libraries(): List<LauncherLibrary> =
        (LauncherJson.libraries(parse(versionJson(id)), os, x86) + LauncherJson.libraries(parse(versionJson(minecraft)), os, x86))
            .distinctBy { it.path }

    private fun runInstaller(installer: File, java: File, exec: ExecOperations, logger: Logger) {
        logger.lifecycle("Installing Forge $id into $dir for the production smoke test.")
        val profiles = dir.resolve("launcher_profiles.json")
        if (!profiles.isFile) profiles.writeText("{\"profiles\":{}}", Charsets.UTF_8)
        val result = exec.exec {
            executable(java)
            args("-jar", installer.absolutePath, "--installClient", dir.absolutePath)
            workingDir(dir)
            isIgnoreExitValue = true
        }
        if (result.exitValue != 0 || !versionJson(id).isFile) {
            throw GradleException("The Forge installer for $id failed with exit code ${result.exitValue}. Read its output above.")
        }
    }

    private fun downloadVanillaJson() {
        val manifest = JsonParser.parseString(download(MANIFEST).toString(Charsets.UTF_8)).asJsonObject
        val entry = manifest.getAsJsonArray("versions").map { it.asJsonObject }.firstOrNull { it["id"].asString == minecraft }
            ?: throw GradleException("Mojang's version manifest has no Minecraft $minecraft.")
        writeAtomically(versionJson(minecraft), download(entry["url"].asString))
    }

    private fun downloadLibrary(library: LauncherLibrary) {
        val url = library.url ?: throw GradleException(
            "Forge $id needs libraries/${library.path}, which the installer did not provide and which has no download URL.",
        )
        val bytes = download(url)
        if (library.sha1 != null && sha1(bytes) != library.sha1) {
            throw GradleException("$url does not match its SHA-1 ${library.sha1}. Run the task again; if it keeps failing, the download is corrupt.")
        }
        writeAtomically(dir.resolve("libraries/${library.path}"), bytes)
    }

    private fun download(url: String): ByteArray {
        val response = http.send(HttpRequest.newBuilder(URI(url)).timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofByteArray())
        if (response.statusCode() != 200) throw GradleException("Downloading $url failed with HTTP ${response.statusCode()}.")
        return response.body()
    }

    private fun writeAtomically(file: File, bytes: ByteArray) {
        file.parentFile.mkdirs()
        val temp = File(file.parentFile, "${file.name}.${ProcessHandle.current().pid()}.tmp")
        temp.writeBytes(bytes)
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun sha1(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun parse(file: File): JsonObject = JsonParser.parseString(file.readText(Charsets.UTF_8)).asJsonObject

    companion object {
        const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    }
}

class MarkerStream(private val target: OutputStream, private val marker: String) : OutputStream() {
    private val line = ByteArrayOutputStream()

    var seen: Boolean = false
        private set

    override fun write(b: Int) {
        target.write(b)
        if (b == '\n'.code) check() else line.write(b)
    }

    override fun flush() {
        check()
        target.flush()
    }

    private fun check() {
        if (marker in line.toString(Charsets.UTF_8)) seen = true
        line.reset()
    }
}

@DisableCachingByDefault(because = "Launches Minecraft.")
abstract class ForgeProductionRunTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Classpath
    abstract val installer: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val mods: ConfigurableFileCollection

    @get:Input
    abstract val minecraftVersion: Property<String>

    @get:Input
    abstract val forgeVersion: Property<String>

    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val jvmArgs: ListProperty<String>

    @get:Internal
    abstract val installDir: DirectoryProperty

    @get:Internal
    abstract val sharedAssetsDir: DirectoryProperty

    @get:Internal
    abstract val runDir: DirectoryProperty

    @get:Nested
    abstract val javaLauncher: Property<JavaLauncher>

    init {
        outputs.upToDateWhen { false }
    }

    companion object {
        const val XVFB_RUN = "xvfb-run"
    }

    @TaskAction
    fun run() {
        val java = javaLauncher.get().executablePath.asFile
        val client = ForgeClient(installDir.get().asFile, minecraftVersion.get(), forgeVersion.get())
        client.install(installer.singleFile, java, exec, logger)

        val shared = sharedAssetsDir.orNull?.asFile
        val assets = if (shared != null && shared.resolve("indexes/${client.assetIndex()}.json").isFile) shared else client.dir.resolve("assets")
        client.ensureAssetIndex(assets)

        val run = runDir.get().asFile
        val modsDir = run.resolve("mods")
        modsDir.deleteRecursively()
        modsDir.mkdirs()
        mods.files.filter(File::isFile).forEach { it.copyTo(modsDir.resolve(it.name)) }

        val extra = jvmArgs.get() + "-Dpolyfrost.smoke.modId=${modId.get()}"
        val command = client.command(run, assets, extra)
        logger.lifecycle("Launching Forge ${client.id} with ${modsDir.list()?.sorted()?.joinToString()}.")
        val output = MarkerStream(System.out, TestSources.SMOKE_SUCCESS)
        val headless = LauncherJson.osName() == "linux" && System.getenv("DISPLAY").isNullOrEmpty()
        val result = exec.exec {
            if (headless) {
                executable(XVFB_RUN)
                args(listOf("-a", java.absolutePath) + command)
            } else {
                executable(java)
                args(command)
            }
            workingDir(run)
            standardOutput = output
            isIgnoreExitValue = true
        }
        output.flush()
        val log = run.resolve("logs/latest.log")
        if (result.exitValue != 0) {
            throw GradleException(
                "$path: Minecraft exited with code ${result.exitValue}. Read the [polyfrost-smoke] line and the log above, or $log.",
            )
        }
        if (!output.seen) {
            throw GradleException(
                "$path: Minecraft exited before the smoke test reached the title screen, so the mixins were never audited. " +
                    "Check whether a mod closes the game early, and read $log.",
            )
        }
    }
}
