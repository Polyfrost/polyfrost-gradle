package org.polyfrost.gradle.validation

import java.math.BigDecimal
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.validation.DuplicateKey
import org.polyfrost.gradle.features.validation.JsonSyntaxException
import org.polyfrost.gradle.features.validation.StrictJson

class StrictJsonTest {
    @Test
    fun `parses objects arrays numbers and escapes in order`() {
        val doc = StrictJson.parse("\uFEFF{\"b\": [1, -2.5e3, true, null], \"a\": \"x\\u0041\\n\"}")
        val value = doc.value as Map<*, *>
        assertEquals(listOf("b", "a"), value.keys.toList())
        assertEquals(listOf(BigDecimal("1"), BigDecimal("-2.5e3"), true, null), value["b"])
        assertEquals("xA\n", value["a"])
        assertTrue(doc.duplicates.isEmpty())
    }

    @Test
    fun `records duplicate keys with both lines`() {
        val doc = StrictJson.parse(Fixtures.text("lang/duplicate.json"))
        assertEquals(listOf(DuplicateKey(emptyList(), "example.title", 4, 2)), doc.duplicates)
        assertEquals(mapOf("example.title" to 2, "example.mode.on" to 3), doc.topLevelKeyLines)
    }

    @Test
    fun `nested duplicates carry their path`() {
        val doc = StrictJson.parse("{\"a\": {\"x\": 1,\n\"x\": 2}}")
        assertEquals(listOf(DuplicateKey(listOf("a"), "x", 2, 1)), doc.duplicates)
    }

    @Test
    fun `comments parse only when allowed and keep line numbers`() {
        val text = listOf("// a", "{", "  /* b", "  c */ \"required\": true,", "  # d", "  \"package\": \"x\"", "}").joinToString("\n")
        assertThrows(JsonSyntaxException::class.java) { StrictJson.parse(text) }
        val doc = StrictJson.parse(text, allowComments = true)
        assertEquals(true, (doc.value as Map<*, *>)["required"])
        assertEquals(4, doc.lineOf("required"))
        assertEquals(6, doc.lineOf("package"))
    }

    @Test
    fun `rejects a trailing comma with its line`() {
        val error = assertThrows(JsonSyntaxException::class.java) { StrictJson.parse(Fixtures.text("json/trailing-comma.json")) }
        assertEquals(4, error.line)
    }

    @Test
    fun `rejects unquoted keys and trailing garbage`() {
        assertEquals(3, assertThrows(JsonSyntaxException::class.java) { StrictJson.parse(Fixtures.text("json/unquoted-key.mcmeta")) }.line)
        assertThrows(JsonSyntaxException::class.java) { StrictJson.parse("{a: 1}") }
        assertThrows(JsonSyntaxException::class.java) { StrictJson.parse("{} {}") }
        assertThrows(JsonSyntaxException::class.java) { StrictJson.parse("[01]") }
        assertThrows(JsonSyntaxException::class.java) { StrictJson.parse("\"tab\there\"") }
        assertThrows(JsonSyntaxException::class.java) { StrictJson.parse("") }
    }
}
