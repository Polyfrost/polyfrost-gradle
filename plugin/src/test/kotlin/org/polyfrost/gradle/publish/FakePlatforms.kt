package org.polyfrost.gradle.publish

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Stands in for Modrinth, CurseForge, GitHub and a Maven repository, and remembers what was uploaded.
 */
class FakePlatforms : AutoCloseable {
    val modrinth = CopyOnWriteArrayList<String>()
    private val modrinthNumbers = CopyOnWriteArrayList<String>()
    val curseforge = CopyOnWriteArrayList<String>()
    val github = CopyOnWriteArrayList<String>()
    val maven = CopyOnWriteArrayList<String>()

    @Volatile
    var githubReleases = 0

    // GitHub answers a token that can't write to a repository as if there were none
    @Volatile
    var githubWritable = true

    // Modrinth hides a draft project from a token that can't read it
    @Volatile
    var modrinthReadable = true

    // whether GitHub kept a file whose upload broke off
    @Volatile
    var githubBroken = false

    // null while curseforge.com answers with a web page, and false while it hides files that are still under review
    @Volatile
    var curseforgeApproved: Boolean? = null

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    val url: String get() = "http://127.0.0.1:${server.address.port}"

    // points every platform a project sets up here
    val script: String
        get() = """
            pluginManager.withPlugin("me.modmuss50.mod-publish-plugin") {
                configure<me.modmuss50.mpp.ModPublishExtension> {
                    platforms.withType<me.modmuss50.mpp.platforms.modrinth.Modrinth>().configureEach { apiEndpoint = "$url" }
                    platforms.withType<me.modmuss50.mpp.platforms.curseforge.Curseforge>().configureEach { apiEndpoint = "$url" }
                    platforms.withType<me.modmuss50.mpp.platforms.github.Github>().configureEach { apiEndpoint = "$url" }
                }
            }
        """.trimIndent()

    init {
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readAllBytes().toString(Charsets.ISO_8859_1)
            val answer = answer(exchange, exchange.requestMethod, exchange.requestURI.path, body)
            val bytes = (answer ?: "{}").toByteArray()
            exchange.sendResponseHeaders(if (answer == null) 404 else 200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    override fun close() = server.stop(0)

    private fun answer(exchange: HttpExchange, method: String, path: String, body: String): String? = when {
        path.startsWith("/maven/") -> maven(method, path)
        path.startsWith("/repos/") || path == "/upload" -> github(exchange, method, path)
        path.endsWith("/check") -> """{"id":"AAAAAAAA"}"""
        path == "/version" -> {
            modrinth += primaryFile(body)
            modrinthNumbers += checkNotNull(Regex("\"version_number\":\"([^\"]+)\"").find(body)).groupValues[1]
            """{"id":"BBBBBBBB","project_id":"abcdefgh","author_id":"CCCCCCCC"}"""
        }
        path == "/project/abcdefgh/version" -> modrinth.zip(modrinthNumbers).takeIf { modrinthReadable }?.joinToString(",", "[", "]") { (file, number) ->
            """{"version_number":"$number","files":[{"filename":"$file"}]}"""
        }
        path == "/api/game/version-types" ->
            """[{"id":1,"name":"26","slug":"minecraft-26"},{"id":2,"name":"Loader","slug":"modloader"},{"id":3,"name":"Side","slug":"environment"}]"""
        path == "/api/game/versions" -> listOf("26.1" to 1, "26.3" to 1, "Fabric" to 2, "Client" to 3)
            .mapIndexed { id, (name, type) -> """{"id":$id,"gameVersionTypeID":$type,"name":"$name","slug":"x"}""" }
            .joinToString(",", "[", "]")
        path.endsWith("/upload-file") -> {
            curseforge += primaryFile(body)
            """{"id":${curseforge.size}}"""
        }
        path.startsWith("/api/v1/mods/") -> when (curseforgeApproved) {
            null -> "<html>Just a moment...</html>"
            // the site lists files under other names than they were uploaded with
            else -> curseforge.filter { curseforgeApproved == true }.joinToString(",", "{\"data\":[", "]}") { """{"fileName":"${it.replace('+', '-')}"}""" }
        }
        else -> null
    }

    private fun github(exchange: HttpExchange, method: String, path: String): String? = when {
        path == "/upload" -> {
            // GitHub refuses a second file with the same name, but the test only needs to see that it was sent
            github += exchange.requestURI.query.removePrefix("name=")
            "{}"
        }
        path == "/repos/Polyfrost/Example" -> """{"full_name":"Polyfrost/Example"}"""
        path.contains("/git/ref/") -> "{}"
        method == "POST" && !githubWritable -> null
        method == "POST" -> {
            githubReleases++
            release()
        }
        path.contains("/releases/") && githubReleases > 0 -> release()
        else -> null
    }

    private fun release(): String {
        val state = if (githubBroken) "starter" else "uploaded"
        val assets = github.joinToString(",") { """{"name":"$it","state":"$state"}""" }
        return """{"id":7,"html_url":"$url/release","upload_url":"$url/upload{?name,label}","assets":[$assets]}"""
    }

    private fun maven(method: String, path: String): String? {
        if (method == "PUT") {
            maven += path.substringAfterLast('/')
            return "{}"
        }
        return if (path.endsWith("/maven-metadata.xml") && maven.isNotEmpty()) {
            "<metadata><groupId>org.polyfrost</groupId><artifactId>example</artifactId><versioning><versions><version>1.0.0</version></versions></versioning></metadata>"
        } else {
            null
        }
    }

    private fun primaryFile(body: String): String = Regex("filename=\"([^\"]+)\"").findAll(body).map { it.groupValues[1] }.first()
}
