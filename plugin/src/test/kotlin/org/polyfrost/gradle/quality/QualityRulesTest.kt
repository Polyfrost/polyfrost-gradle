package org.polyfrost.gradle.quality

import com.google.gson.JsonParser
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.QualityFeature

class QualityRulesTest {
    private val upstream = File("../mixin-lint/src/main/resources/org/polyfrost/lint/mixin/rules.json")

    @Test
    fun `every mixin lint rule is listed with the same text as the mixin lint jar`() {
        val expected = JsonParser.parseString(upstream.readText()).asJsonArray.map { it.asJsonObject }
        val rules = QualityFeature.rules.filter { it.tool == "mixin-lint" }.associateBy { it.id }
        assertEquals(expected.map { it["id"].asString }.toSet(), rules.keys)
        for (entry in expected) {
            val rule = rules.getValue(entry["id"].asString)
            assertEquals(Severity.valueOf(entry["severity"].asString), rule.severity)
            assertEquals(entry["summary"].asString, rule.summary)
            assertEquals(entry["fix"].asString, rule.fix)
        }
    }

    @Test
    fun `rule ids are unique and cover every check the feature registers`() {
        val ids = QualityFeature.rules.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val required = listOf(
            "UnnecessarilyFullyQualified",
            "MissingOverride",
            "UnusedVariable",
            "UnusedMethod",
            "ReferenceEquality",
            "DefaultCharset",
            "StringCaseLocaleUsage",
            "quality.javac-werror",
            "quality.kotlinc-werror",
            "ForbiddenMethodCall",
            "UnnecessaryFullyQualifiedName",
            "quality.detekt",
            "quality.unused-import",
            "quality.wildcard-import",
        )
        for (id in required) assertTrue(id in ids, "missing rule $id")
        assertTrue(QualityFeature.rules.all { it.summary.isNotBlank() && it.fix.isNotBlank() })
    }
}
