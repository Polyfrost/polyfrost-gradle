package org.polyfrost.gradle.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.validation.ModJsonChecks
import org.polyfrost.gradle.features.validation.ModJsonInput
import org.polyfrost.gradle.features.validation.Problem
import org.polyfrost.gradle.features.validation.ValidationRules

class ModJsonChecksTest {
    private val resources = setOf("icon.png", "mixins.example.json", "mixins.example.client.json", "example.ct")
    private val classes = setOf("org.example.mod.ExampleEntrypoint", "org.example.mod.Main")
    private val compiled = mapOf(
        ModJsonChecks.ONECONFIG to "1.8.0",
        ModJsonChecks.FABRIC_LOADER to "0.19.3",
        ModJsonChecks.POLYCOMPOSE to "1.2.0",
    )

    private fun run(
        fixture: String,
        resources: Set<String> = this.resources,
        classes: Set<String> = this.classes,
        compiled: Map<String, String> = this.compiled,
        kotlin: Boolean = false,
        advertised: List<String> = emptyList(),
    ): List<Problem> = ModJsonChecks.check(
        ModJsonInput(
            "src/main/resources/fabric.mod.json",
            Fixtures.text("modjson/$fixture"),
            "example",
            "1.0.0",
            resources::contains,
            classes::contains,
            compiled,
            kotlin,
            advertised,
        ),
    )

    @Test
    fun `a complete fabric mod json passes`() {
        assertEquals(emptyList<Problem>(), run("valid.json"))
    }

    @Test
    fun `every advertised Minecraft version must be one the jar accepts`() {
        val accepted = Fixtures.text("modjson/valid.json").let { Regex(""""minecraft": "([0-9.]+)"""").find(it) }
        assertEquals(emptyList<Problem>(), run("valid.json", advertised = listOf(checkNotNull(accepted).groupValues[1])))
        val problems = run("valid.json", advertised = listOf(accepted.groupValues[1], "1.7.10"))
        Fixtures.assertRules(listOf(ValidationRules.modJsonAdvertisedVersion), problems)
        assertTrue("1.7.10" in problems.single().format(), problems.single().format())
    }

    @Test
    fun `missing and wrong required fields are reported one by one`() {
        val problems = run("missing-fields.json", compiled = emptyMap())
        Fixtures.assertRules(List(6) { ValidationRules.modJsonFields }, problems)
        val text = problems.joinToString("\n") { it.format() }
        assertTrue("\"schemaVersion\" is 2" in text, text)
        assertTrue("\"id\" is \"other\"" in text, text)
        assertTrue("\"version\" is \"0.9.0\"" in text, text)
        assertTrue("no \"name\"" in text, text)
        assertTrue("no \"environment\"" in text, text)
        assertTrue("depends.fabricloader" in text, text)
    }

    @Test
    fun `entrypoint classes must be compiled`() {
        val problems = run("valid.json", classes = setOf("org.example.mod.Main"))
        Fixtures.assertRules(listOf(ValidationRules.modJsonEntrypoint), problems)
        assertTrue("org.example.mod.ExampleEntrypoint" in problems.single().message)
        assertEquals(13, problems.single().line)
    }

    @Test
    fun `entrypoint method references check the owning class`() {
        val problems = run("valid.json", classes = setOf("org.example.mod.ExampleEntrypoint"))
        assertTrue("org.example.mod.Main::init" in problems.single().message, problems.single().format())
    }

    @Test
    fun `mixin configs icon and access widener must exist`() {
        val problems = run("valid.json", resources = setOf("mixins.example.json"))
        Fixtures.assertRules(List(3) { ValidationRules.modJsonFile }, problems)
        val text = problems.joinToString("\n") { it.format() }
        assertTrue("mixins.example.client.json" in text && "icon.png" in text && "example.ct" in text, text)
    }

    @Test
    fun `depends lower bounds below the compiled versions fail`() {
        val problems = run("low-bounds.json")
        Fixtures.assertRules(List(3) { ValidationRules.modJsonDependencyBound }, problems)
        val text = problems.joinToString("\n") { it.format() }
        assertTrue("depends.oneconfig allows 1.7.0" in text && "OneConfig 1.8.0" in text, text)
        assertTrue("depends.fabricloader allows 0.15.0" in text, text)
        // players have whatever Fabric API their other mods needed
        assertTrue("fabric-api" !in text, text)
        assertTrue("depends.polycompose allows 1.0.0" in text, text)
    }

    @Test
    fun `bounds are skipped for libraries this node does not compile against`() {
        assertEquals(emptyList<Problem>(), run("low-bounds.json", compiled = emptyMap()))
    }

    @Test
    fun `a kotlin mod needs fabric language kotlin unless it depends on oneconfig`() {
        assertEquals(emptyList<Problem>(), run("valid.json", kotlin = true))
        assertEquals(1, Fixtures.only(run("no-oneconfig.json", compiled = emptyMap(), kotlin = true), ValidationRules.modJsonKotlin).size)
        assertEquals(emptyList<Problem>(), Fixtures.only(run("no-oneconfig.json", compiled = emptyMap()), ValidationRules.modJsonKotlin))
    }

    @Test
    fun `compiling against OneConfig requires a OneConfig dependency`() {
        val problems = run("no-oneconfig.json")
        Fixtures.assertRules(listOf(ValidationRules.modJsonDependencyBound), problems)
        assertTrue("oneconfigv1" in problems.single().fix, problems.single().format())
    }
}
