package org.polyfrost.gradle.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.validation.MixinConfigChecks
import org.polyfrost.gradle.features.validation.Problem
import org.polyfrost.gradle.features.validation.StrictJson
import org.polyfrost.gradle.features.validation.ValidationRules

class MixinConfigChecksTest {
    private fun run(fixture: String, java: Int = 21) =
        MixinConfigChecks.check("src/main/resources/$fixture", Fixtures.text("mixin/$fixture"), java)

    @Test
    fun `lists every config fabric mod json loads`() {
        val modJson = StrictJson.parse(Fixtures.text("modjson/valid.json")).value
        assertEquals(listOf("mixins.example.json", "mixins.example.client.json"), MixinConfigChecks.configsOf(modJson))
    }

    @Test
    fun `class lists in a source config fail because Fletching Table registers mixins`() {
        val text = """
            {
              "package": "a.mixin",
              "mixins": [],
              "client": [
                "FooMixin"
              ],
              "server": []
            }
        """.trimIndent()
        val problems = MixinConfigChecks.listed("src/main/resources/mixins.a.json", text)
        Fixtures.assertRules(listOf(ValidationRules.mixinListed), problems)
        assertEquals(4, problems.single().line)
    }

    @Test
    fun `a strict config passes`() {
        assertEquals(emptyList<Problem>(), run("valid.json"))
    }

    @Test
    fun `required false fails`() {
        val problems = run("not-required.json")
        Fixtures.assertRules(listOf(ValidationRules.mixinConfigRequired), problems)
        assertEquals(2, problems.single().line)
    }

    @Test
    fun `missing defaultRequire fails`() {
        Fixtures.assertRules(listOf(ValidationRules.mixinDefaultRequire), run("no-default-require.json"))
    }

    @Test
    fun `a compatibility level for another java version fails with the expected level`() {
        val problems = run("java8.json")
        Fixtures.assertRules(listOf(ValidationRules.mixinCompatibilityLevel), problems)
        assertTrue("JAVA_8" in problems.single().message && "JAVA_21" in problems.single().message, problems.single().format())
        Fixtures.assertRules(listOf(ValidationRules.mixinCompatibilityLevel), run("valid.json", java = 25))
    }

    @Test
    fun `a missing min version fails`() {
        Fixtures.assertRules(listOf(ValidationRules.mixinMinVersion), run("no-min-version.json"))
    }
}
