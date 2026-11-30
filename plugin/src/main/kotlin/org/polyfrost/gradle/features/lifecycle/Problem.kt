package org.polyfrost.gradle.features.lifecycle

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import org.polyfrost.gradle.Severity

data class Problem(
    val path: String,
    val line: Int,
    val tool: String,
    val rule: String,
    val severity: Severity,
    val message: String,
    val fix: String,
)

object ProblemReports {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun write(file: File, problems: List<Problem>) {
        file.parentFile.mkdirs()
        val array = JsonArray()
        problems.forEach { problem ->
            array.add(
                JsonObject().apply {
                    addProperty("path", problem.path)
                    addProperty("line", problem.line)
                    addProperty("tool", problem.tool)
                    addProperty("rule", problem.rule)
                    addProperty("severity", problem.severity.name)
                    addProperty("message", problem.message)
                    addProperty("fix", problem.fix)
                },
            )
        }
        file.writeText(gson.toJson(JsonObject().apply { add("problems", array) }) + "\n", Charsets.UTF_8)
    }

    fun read(file: File): List<Problem> {
        if (!file.isFile) return emptyList()
        val root = JsonParser.parseString(file.readText(Charsets.UTF_8)).asJsonObject
        return root.getAsJsonArray("problems").map { element ->
            val obj = element.asJsonObject
            Problem(
                path = obj.get("path").asString,
                line = obj.get("line").asInt,
                tool = obj.get("tool").asString,
                rule = obj.get("rule").asString,
                severity = Severity.valueOf(obj.get("severity").asString),
                message = obj.get("message").asString,
                fix = obj.get("fix").asString,
            )
        }
    }

    fun relativePath(root: File, file: File): String =
        file.absoluteFile.relativeToOrSelf(root.absoluteFile).invariantSeparatorsPath
}
