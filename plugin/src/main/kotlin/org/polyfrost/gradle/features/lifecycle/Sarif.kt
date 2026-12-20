package org.polyfrost.gradle.features.lifecycle

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.net.URI
import org.polyfrost.gradle.PluginInfo
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity

object Sarif {
    const val SCHEMA = "https://json.schemastore.org/sarif-2.1.0.json"
    const val VERSION = "2.1.0"
    const val TOOL = "polyfrost"

    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun fromProblems(problems: List<Problem>, rules: List<Rule>): JsonObject {
        val known = rules.associateBy { it.id }
        val ruleIds = problems.map { it.rule }.distinct().sorted()
        val driver = JsonObject().apply {
            addProperty("name", TOOL)
            addProperty("informationUri", "https://github.com/Polyfrost")
            runCatching { PluginInfo.version }.getOrNull()?.let { addProperty("version", it) }
            add(
                "rules",
                JsonArray().apply {
                    ruleIds.forEach { id ->
                        val rule = known[id]
                        val sample = problems.first { it.rule == id }
                        add(
                            JsonObject().apply {
                                addProperty("id", id)
                                add("shortDescription", text(rule?.summary ?: sample.message))
                                add("help", text(rule?.fix ?: sample.fix))
                                add(
                                    "defaultConfiguration",
                                    JsonObject().apply { addProperty("level", level(rule?.severity ?: sample.severity)) },
                                )
                            },
                        )
                    }
                },
            )
        }
        val results = JsonArray()
        problems.forEach { problem ->
            results.add(
                JsonObject().apply {
                    addProperty("ruleId", problem.rule)
                    addProperty("level", level(problem.severity))
                    add("message", text(listOf(problem.message, problem.fix).filter { it.isNotBlank() }.joinToString(" ")))
                    add("locations", JsonArray().apply { add(location(problem)) })
                },
            )
        }
        val run = JsonObject().apply {
            add("tool", JsonObject().apply { add("driver", driver) })
            add("results", results)
        }
        return document(JsonArray().apply { add(run) })
    }

    /**
     * Merges the runs of [documents], each keyed by a name that stays the same between builds. With a
     * [category], every run gets its own code scanning category under it, since GitHub rejects several runs
     * in one upload that share a category.
     */
    fun merge(documents: List<Pair<String, JsonObject>>, category: String?): JsonObject {
        val runs = JsonArray()
        documents.forEach { (key, doc) ->
            val own = doc.getAsJsonArray("runs") ?: return@forEach
            own.forEachIndexed { i, element ->
                val run = element.deepCopy().asJsonObject
                if (category != null) {
                    val id = if (own.size() == 1) "$category/$key/" else "$category/$key/$i/"
                    run.add("automationDetails", JsonObject().apply { addProperty("id", id) })
                }
                runs.add(run)
            }
        }
        return document(runs)
    }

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

    fun write(file: File, document: JsonObject) {
        file.parentFile.mkdirs()
        file.writeText(gson.toJson(document) + "\n", Charsets.UTF_8)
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

    private fun location(problem: Problem): JsonObject = JsonObject().apply {
        add(
            "physicalLocation",
            JsonObject().apply {
                add("artifactLocation", JsonObject().apply { addProperty("uri", problem.path) })
                if (problem.line > 0) add("region", JsonObject().apply { addProperty("startLine", problem.line) })
            },
        )
    }

    private fun document(runs: JsonArray): JsonObject = JsonObject().apply {
        addProperty("\$schema", SCHEMA)
        addProperty("version", VERSION)
        add("runs", runs)
    }

    private fun level(severity: Severity) = if (severity == Severity.ERROR) "error" else "warning"

    private fun text(value: String) = JsonObject().apply { addProperty("text", value) }

    private fun JsonObject.string(key: String): String? = get(key)?.takeUnless(JsonElement::isJsonNull)?.asString
}
