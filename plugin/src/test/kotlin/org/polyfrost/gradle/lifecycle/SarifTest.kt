package org.polyfrost.gradle.lifecycle

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.Sarif

class SarifTest {
    @TempDir
    lateinit var dir: File

    private fun detektSarif(uri: String, ruleId: String = "MagicNumber", line: Int = 7): JsonObject = JsonParser.parseString(
        """
        {
          "${'$'}schema": "https://json.schemastore.org/sarif-2.1.0.json",
          "version": "2.1.0",
          "runs": [{
            "tool": {"driver": {"name": "detekt", "rules": [
              {"id": "detekt.style.$ruleId", "name": "$ruleId",
               "shortDescription": {"text": "Report magic numbers."},
               "helpUri": "https://detekt.dev/docs/rules/style#$ruleId"}
            ]}},
            "results": [{
              "ruleId": "detekt.style.$ruleId",
              "level": "warning",
              "message": {"text": "This expression contains a magic number."},
              "locations": [{"physicalLocation": {
                "artifactLocation": {"uri": "$uri"},
                "region": {"startLine": $line, "startColumn": 3}
              }}]
            }]
          }]
        }
        """.trimIndent(),
    ).asJsonObject

    private val rule = Rule("validation.json-syntax", "polyfrost", Severity.WARNING, "Not strict JSON.", "Fix the syntax.")

    private val problem = Problem(
        "src/main/kotlin/A.kt", 4, "polyfrost", "validation.json-syntax", Severity.WARNING,
        "This comment describes what the code used to do.", "Fix the syntax.",
    )

    @Test
    fun `plugin problems become one polyfrost run with rule metadata`() {
        val doc = Sarif.fromProblems(listOf(problem), listOf(rule))
        assertEquals("2.1.0", doc.get("version").asString)
        val run = doc.getAsJsonArray("runs").single().asJsonObject
        val driver = run.getAsJsonObject("tool").getAsJsonObject("driver")
        assertEquals("polyfrost", driver.get("name").asString)
        val ruleJson = driver.getAsJsonArray("rules").single().asJsonObject
        assertEquals("validation.json-syntax", ruleJson.get("id").asString)
        assertEquals("Fix the syntax.", ruleJson.getAsJsonObject("help").get("text").asString)
        val result = run.getAsJsonArray("results").single().asJsonObject
        assertEquals("warning", result.get("level").asString)
        assertEquals("validation.json-syntax", result.get("ruleId").asString)
        val location = result.getAsJsonArray("locations").single().asJsonObject.getAsJsonObject("physicalLocation")
        assertEquals("src/main/kotlin/A.kt", location.getAsJsonObject("artifactLocation").get("uri").asString)
        assertEquals(4, location.getAsJsonObject("region").get("startLine").asInt)
    }

    private val documents = listOf(
        "a/detektMain" to detektSarif("src/A.kt"),
        "polyfrost" to Sarif.fromProblems(listOf(problem), listOf(rule)),
        "b/detektMain" to detektSarif("src/B.kt", "MaxLineLength"),
    )

    @Test
    fun `merge keeps every run from every document in order`() {
        val merged = Sarif.merge(documents, null)
        val runs = merged.getAsJsonArray("runs").map { it.asJsonObject }
        assertEquals(listOf("detekt", "polyfrost", "detekt"), runs.map { it.getAsJsonObject("tool").getAsJsonObject("driver").get("name").asString })
        assertEquals("2.1.0", merged.get("version").asString)
        assertTrue(merged.get("\$schema").asString.contains("sarif"))
    }

    @Test
    fun `merge gives every run its own code scanning category`() {
        val runs = Sarif.merge(documents, "polyfrost-26.4-fabric").getAsJsonArray("runs").map { it.asJsonObject }
        assertEquals(
            listOf("polyfrost-26.4-fabric/a/detektMain/", "polyfrost-26.4-fabric/polyfrost/", "polyfrost-26.4-fabric/b/detektMain/"),
            runs.map { it.getAsJsonObject("automationDetails")?.get("id")?.asString },
        )
    }

    @Test
    fun `merging nothing still gives a valid empty document`() {
        val merged = Sarif.merge(emptyList(), null)
        assertEquals(0, merged.getAsJsonArray("runs").size())
    }

    @Test
    fun `detekt results turn into summary problems relative to the root`() {
        val absolute = dir.resolve("src/main/kotlin/A.kt").toURI().toString()
        val problems = Sarif.problems(detektSarif(absolute), dir)
        assertEquals(
            listOf(
                Problem(
                    "src/main/kotlin/A.kt", 7, "detekt", "MagicNumber", Severity.WARNING,
                    "This expression contains a magic number.", "Report magic numbers. See https://detekt.dev/docs/rules/style#MagicNumber",
                ),
            ),
            problems,
        )
    }

    @Test
    fun `relative uris stay relative and error levels map to errors`() {
        val doc = detektSarif("src/main/kotlin/B.kt")
        doc.getAsJsonArray("runs")[0].asJsonObject.getAsJsonArray("results")[0].asJsonObject.addProperty("level", "error")
        val problem = Sarif.problems(doc, dir).single()
        assertEquals("src/main/kotlin/B.kt", problem.path)
        assertEquals(Severity.ERROR, problem.severity)
    }

    @Test
    fun `write and read round trip through a file`() {
        val file = dir.resolve("out/merged.sarif")
        Sarif.write(file, Sarif.merge(listOf("detekt" to detektSarif("src/A.kt")), null))
        val reread = Sarif.read(file)
        assertEquals(1, reread.getAsJsonArray("runs").size())
    }
}
