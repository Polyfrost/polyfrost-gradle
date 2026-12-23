package org.polyfrost.gradle.features.publish

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import me.modmuss50.mpp.PublishModTask
import me.modmuss50.mpp.platforms.curseforge.Curseforge
import me.modmuss50.mpp.platforms.github.Github
import me.modmuss50.mpp.platforms.modrinth.Modrinth
import org.gradle.api.Project
import org.gradle.api.logging.Logger
import org.polyfrost.gradle.PluginInfo

/**
 * Finds the uploads of a release that are already public, so running a release again uploads only what is missing.
 */
object PublishedUploads {
    private const val CURSEFORGE_UPLOADS = "https://minecraft.curseforge.com"
    private const val CURSEFORGE_SITE = "https://www.curseforge.com"
    private const val GITHUB_API = "https://api.github.com"
    private const val TIMEOUT_MILLIS = 30_000

    // CurseForge shows a file only after its review, so this machine has to remember what it uploaded
    fun curseforgeRecord(project: Project): File = project.gradle.gradleUserHomeDir.resolve("polyfrost/curseforge-uploads.txt")

    fun record(task: PublishModTask, version: String, record: File) {
        val platform = task.platform as? Curseforge ?: return
        record.parentFile.mkdirs()
        record.appendText(entry(platform, version) + "\n", Charsets.UTF_8)
    }

    /**
     * Says where the files [task] uploads for the release [version] already are, or returns null when they still have to
     * be uploaded.
     */
    fun find(task: PublishModTask, version: String, record: File): String? = when (val platform = task.platform) {
        is Modrinth -> onModrinth(platform, task.logger)
        is Curseforge -> onCurseforge(platform, version, record, task.logger)
        is Github -> onGithub(platform, task.result.get().asFile)
        else -> null
    }

    /**
     * Whether [version] is a finished release in the Maven repository at [url]. The version is added to
     * `maven-metadata.xml` last, so a publication that broke off doesn't count.
     */
    fun onMaven(url: URI, group: String, artifact: String, version: String): Boolean {
        if (version.endsWith("-SNAPSHOT")) return false
        val metadata = try {
            get("${url.toString().trimEnd('/')}/${group.replace('.', '/')}/$artifact/maven-metadata.xml")
        } catch (e: IOException) {
            // such as a private repository, which refuses a request without credentials
            null
        }
        return metadata != null && "<version>$version</version>" in metadata
    }

    private fun onModrinth(platform: Modrinth, logger: Logger): String? {
        val file = platform.file.get().asFile.name
        val versions = get(
            "${platform.apiEndpoint.get()}/project/${platform.projectId.get()}/version?include_changelog=false",
            mapOf("Authorization" to platform.accessToken.get()),
        )
        if (versions == null) {
            logger.warn("warning: Could not check whether $file is already on Modrinth, so it is uploaded: the token can't read the versions of a draft project.")
            return null
        }
        val published = JsonParser.parseString(versions).asJsonArray.map(JsonElement::getAsJsonObject).any { release ->
            release.text("version_number") == platform.version.get() && file in release.objects("files").map { it.text("filename") }
        }
        return if (published) "$file is already on Modrinth." else null
    }

    private fun onCurseforge(platform: Curseforge, version: String, record: File, logger: Logger): String? {
        val file = platform.file.get().asFile.name
        val entry = entry(platform, version)
        if (record.isFile && entry in record.readLines()) {
            return "$file was uploaded to CurseForge before. It is listed in $record , so remove the line \"$entry\" to upload it again."
        }
        // without the version in its name, the file can't be told from the one of another release
        if (version !in file) return null
        val site = platform.apiEndpoint.get().let { if (it == CURSEFORGE_UPLOADS) CURSEFORGE_SITE else it }
        val url = "$site/api/v1/mods/${platform.projectId.get()}/files?pageIndex=0&pageSize=50&sort=dateCreated&sortDescending=true&removeAlphas=false"
        val files = runCatching {
            JsonParser.parseString(checkNotNull(get(url)) { "the file list is gone" }).asJsonObject.objects("data").map { it.text("fileName") }
        }.getOrElse { e ->
            // the site's own API, which can change or refuse automated requests at any time
            logger.warn("warning: Could not check whether $file is already on CurseForge, so it is uploaded: ${e.message}")
            return null
        }
        // CurseForge renames files, such as example-1.0.0+26.4.jar to example-1.0.0-26.4.jar
        return if (file.replace('+', '-') in files.map { it?.replace('+', '-') }) "$file is already on CurseForge." else null
    }

    private fun onGithub(platform: Github, result: File): String? {
        val repository = platform.repository.get()
        val tag = platform.tagName.get()
        val release = get(
            "${platform.apiEndpoint.orNull ?: GITHUB_API}/repos/$repository/releases/tags/$tag",
            mapOf("Authorization" to "token ${platform.accessToken.get()}", "Accept" to "application/vnd.github+json"),
        )?.let { JsonParser.parseString(it).asJsonObject } ?: return null
        val files = (listOfNotNull(platform.file.orNull?.asFile) + platform.additionalFiles.files).map(File::getName)
        // an upload that broke off leaves an empty asset in another state
        val published = release.objects("assets").filter { it.text("state") == "uploaded" }.map { it.text("name") }
        if (!published.containsAll(files)) return null
        if (files.isNotEmpty()) return "${files.first()} is already on GitHub."
        // the uploads that add their files to this release read it from here
        val parent = JsonObject().apply {
            addProperty("type", "github")
            addProperty("repository", repository)
            addProperty("releaseId", release["id"].asLong)
            addProperty("url", release.text("html_url"))
            addProperty("title", platform.announcementTitle.getOrElse("Download from GitHub"))
        }
        result.parentFile.mkdirs()
        result.writeText(parent.toString(), Charsets.UTF_8)
        return "GitHub already has a release for $tag."
    }

    private fun entry(platform: Curseforge, version: String): String = "${platform.projectId.get()} $version ${platform.file.get().asFile.name}"

    private fun JsonObject.text(key: String): String? = get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asString

    private fun JsonObject.objects(key: String): List<JsonObject> = getAsJsonArray(key).map(JsonElement::getAsJsonObject)

    private fun get(url: String, headers: Map<String, String> = emptyMap()): String? {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MILLIS
        connection.readTimeout = TIMEOUT_MILLIS
        connection.setRequestProperty("User-Agent", "polyfrost-gradle/${PluginInfo.version}")
        headers.forEach(connection::setRequestProperty)
        return when (val status = connection.responseCode) {
            HttpURLConnection.HTTP_OK -> connection.inputStream.bufferedReader().use { it.readText() }
            HttpURLConnection.HTTP_NOT_FOUND -> null
            else -> throw IOException("${url.substringBefore('?')} answered with HTTP $status")
        }
    }
}
