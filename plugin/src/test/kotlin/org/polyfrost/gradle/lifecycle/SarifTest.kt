package org.polyfrost.gradle.lifecycle

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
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
}
