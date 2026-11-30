package org.polyfrost.gradle.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.validation.JsonResourceChecks
import org.polyfrost.gradle.features.validation.Problem
import org.polyfrost.gradle.features.validation.ValidationRules

class JsonResourceChecksTest {
    @Test
    fun `json and mcmeta files are checked`() {
        assertTrue(JsonResourceChecks.isJsonResource("assets/example/models/item/icon.json"))
        assertTrue(JsonResourceChecks.isJsonResource("pack.mcmeta"))
        assertTrue(JsonResourceChecks.isJsonResource("assets/example/textures/gui/bar.png.mcmeta"))
        assertFalse(JsonResourceChecks.isJsonResource("assets/example/lang/en_us.json5"))
        assertFalse(JsonResourceChecks.isJsonResource("icon.png"))
    }

    @Test
    fun `valid json passes`() {
        assertEquals(emptyList<Problem>(), JsonResourceChecks.check("valid.json", Fixtures.text("json/valid.json")))
    }

    @Test
    fun `a trailing comma fails with its line`() {
        val problems = JsonResourceChecks.check("src/main/resources/broken.json", Fixtures.text("json/trailing-comma.json"))
        Fixtures.assertRules(listOf(ValidationRules.jsonSyntax), problems)
        assertEquals(4, problems.single().line)
        assertTrue("trailing comma" in problems.single().message, problems.single().format())
    }

    @Test
    fun `an unquoted key in an mcmeta file fails`() {
        val problems = JsonResourceChecks.check("src/main/resources/pack.mcmeta", Fixtures.text("json/unquoted-key.mcmeta"))
        Fixtures.assertRules(listOf(ValidationRules.jsonSyntax), problems)
        assertEquals(3, problems.single().line)
    }
}
