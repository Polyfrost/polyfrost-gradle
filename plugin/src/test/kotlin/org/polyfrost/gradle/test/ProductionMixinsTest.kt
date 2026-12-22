package org.polyfrost.gradle.test

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.ProductionMixins

class ProductionMixinsTest {
    private val strict = """
        {
          // Fletching Table fills in the lists
          "required": true,
          "package": "org.polyfrost.test.mixin",
          "refmap": "test-refmap.json",
          "client": ["A", "B"],
          "injectors": { "defaultRequire": 1, "maxShiftBy": 3 }
        }
    """.trimIndent()

    @Test
    fun `the released config carries on after a missed injection and keeps the rest`() {
        val relaxed = JsonParser.parseString(ProductionMixins.relax(strict))
        val expected = strict.replace("\"required\": true", "\"required\": false").replace("\"defaultRequire\": 1", "\"defaultRequire\": 0")
        assertEquals(JsonParser.parseString(expected), relaxed)
    }

    @Test
    fun `a config without either setting gets both`() {
        assertEquals(
            JsonParser.parseString("""{"package": "a", "required": false, "injectors": {"defaultRequire": 0}}"""),
            JsonParser.parseString(ProductionMixins.relax("""{"package": "a"}""")),
        )
    }

    @Test
    fun `requiring a relaxed config restores the strict one`() {
        assertEquals(JsonParser.parseString(strict), JsonParser.parseString(ProductionMixins.require(ProductionMixins.relax(strict))))
    }
}
