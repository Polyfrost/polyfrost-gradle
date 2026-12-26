package org.polyfrost.gradle.features.lifecycle

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.net.URI
import org.polyfrost.gradle.Severity

object Sarif {
    fun problems(document: JsonObject, root: File): List<Problem> {
        val out = mutableListOf<Problem>()
        document.getAsJsonArray("runs")?.forEach { runElement ->
            val run = runElement.asJsonObject
            val driver = run.getAsJsonObject("tool")?.getAsJsonObject("driver")
            val tool = driver?.string("name")?.lowercase() ?: "sarif"
            val rules = driver?.getAsJsonArray("rules")?.map { it.asJsonObject }?.associateBy { it.string("id").orEmpty() }.orEmpty()
            run.getAsJsonArray("results")?.forEach { resultElement ->
                val result = resultElement.asJsonObject
                val ruleId = result.string("ruleId").orEmpty()
                val rule = rules[ruleId]
                val physical = result.getAsJsonArray("locations")?.firstOrNull()?.asJsonObject?.getAsJsonObject("physicalLocation")
                val uri = physical?.getAsJsonObject("artifactLocation")?.string("uri")
                out += Problem(
                    path = uri?.let { relativize(it, root) } ?: ".",
                    line = physical?.getAsJsonObject("region")?.get("startLine")?.asInt ?: 0,
                    tool = tool,
                    rule = rule?.string("name") ?: ruleId.substringAfterLast('.'),
                    severity = if (result.string("level") == "error") Severity.ERROR else Severity.WARNING,
                    message = result.getAsJsonObject("message")?.string("text").orEmpty(),
                    fix = rule?.let(::ruleFix).orEmpty(),
                )
            }
        }
        return out
    }

    fun read(file: File): JsonObject = JsonParser.parseString(file.readText(Charsets.UTF_8)).asJsonObject

    private fun ruleFix(rule: JsonObject): String {
        val help = rule.getAsJsonObject("help")?.string("text")
        if (!help.isNullOrBlank()) return help
        val description = rule.getAsJsonObject("shortDescription")?.string("text")
            ?: rule.getAsJsonObject("fullDescription")?.string("text")
        val uri = rule.string("helpUri")
        return listOfNotNull(description, uri?.let { "See $it" }).joinToString(" ")
    }

    private fun relativize(uri: String, root: File): String {
        if (!uri.startsWith("file:")) return uri.replace('\\', '/')
        val file = runCatching { File(URI(uri)) }.getOrElse { return uri }
        return ProblemReports.relativePath(root, file)
    }

    private fun JsonObject.string(key: String): String? = get(key)?.takeUnless(JsonElement::isJsonNull)?.asString
}
