package org.polyfrost.gradle.features.quality

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File

data class NodeImportReport(val node: String, val files: Map<String, List<ImportUsage>>)

data class UnusedImportFinding(val path: String, val line: Int, val text: String, val nodes: List<String>) {
    fun message(): String =
        "$path:$line: [polyfrost:${QualityRules.UNUSED_IMPORT}] $text is unused on every Minecraft version " +
            "that compiles it (${nodes.joinToString(", ")}). -> Delete this import line."
}

object UnusedImportIntersection {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun intersect(reports: List<NodeImportReport>): List<UnusedImportFinding> {
        val byKey = linkedMapOf<Pair<String, Int>, MutableList<Pair<String, ImportUsage>>>()
        for (report in reports) {
            for ((path, imports) in report.files) {
                for (import in imports) byKey.getOrPut(path to import.line) { mutableListOf() } += report.node to import
            }
        }
        return byKey.filterValues { uses -> uses.all { it.second.unused } }
            .map { (key, uses) -> UnusedImportFinding(key.first, key.second, uses.first().second.text, uses.map { it.first }) }
            .sortedWith(compareBy({ it.path }, { it.line }))
    }

    fun write(report: NodeImportReport, file: File) {
        val files = JsonObject()
        for ((path, imports) in report.files.toSortedMap()) {
            val array = JsonArray()
            for (import in imports) {
                array.add(
                    JsonObject().apply {
                        addProperty("line", import.line)
                        addProperty("text", import.text)
                        addProperty("name", import.name)
                        addProperty("unused", import.unused)
                    },
                )
            }
            files.add(path, array)
        }
        val root = JsonObject().apply {
            addProperty("node", report.node)
            add("files", files)
        }
        file.parentFile.mkdirs()
        file.writeText(gson.toJson(root), Charsets.UTF_8)
    }

    fun read(file: File): NodeImportReport {
        val root = JsonParser.parseString(file.readText(Charsets.UTF_8)).asJsonObject
        val files = root.getAsJsonObject("files").entrySet().associate { (path, value) ->
            path to value.asJsonArray.map { element ->
                val o = element.asJsonObject
                ImportUsage(o["line"].asInt, o["text"].asString, o["name"].asString, o["unused"].asBoolean)
            }
        }
        return NodeImportReport(root["node"].asString, files)
    }
}
