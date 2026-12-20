package org.polyfrost.gradle.validation

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.validation.ClassScanner
import org.polyfrost.gradle.features.validation.LoadedMixinConfig
import org.polyfrost.gradle.features.validation.MixinInitialiserChecks
import org.polyfrost.gradle.features.validation.MixinListingChecks
import org.polyfrost.gradle.features.validation.StrictJson
import org.polyfrost.gradle.features.validation.ValidationRules

class MixinListingChecksTest {
    @TempDir
    lateinit var dir: File

    private fun index() = ClassScanner.scan(listOf(Fixtures.compileClasses(dir)))

    private fun config() = LoadedMixinConfig(
        "src/main/resources/mixins.example.json",
        StrictJson.parse(Fixtures.text("mixin/listing.json")),
    )

    @Test
    fun `the scanner finds mixin classes through their invisible annotation`() {
        val index = index()
        assertEquals(
            setOf(
                "org/example/mod/mixins/Mixin_Initialised",
                "org/example/mod/mixins/Mixin_InitialisedInline",
                "org/example/mod/mixins/Mixin_Listed",
                "org/example/mod/mixins/Mixin_Unlisted",
                "org/example/mod/mixins/client/Mixin_ClientListed",
            ),
            index.mixins.keys,
        )
        assertEquals("org/example/mod/mixins/Mixin_Unlisted.java", index.mixins["org/example/mod/mixins/Mixin_Unlisted"])
        assertTrue(index.hasClass("org.example.mod.client.Texts"))
    }

    @Test
    fun `an annotated mixin missing from every config fails`() {
        val problems = Fixtures.only(MixinListingChecks.check(listOf(config()), index()), ValidationRules.mixinUnlisted)
        assertEquals(1, problems.size, problems.joinToString { it.format() })
        assertEquals("org/example/mod/mixins/Mixin_Unlisted.java", problems.single().file)
        assertTrue("org.example.mod.mixins.Mixin_Unlisted" in problems.single().message)
    }

    @Test
    fun `a listed class that is not compiled fails at its line`() {
        val problems = Fixtures.only(MixinListingChecks.check(listOf(config()), index()), ValidationRules.mixinMissingClass)
        assertEquals(1, problems.size, problems.joinToString { it.format() })
        assertTrue("org.example.mod.mixins.Mixin_Gone" in problems.single().message)
        assertEquals(11, problems.single().line)
    }

    @Test
    fun `a mixin config that code names by its path counts as loaded`() {
        val resources = mapOf(
            "mixins.example.json" to """{ "package": "org.example.mod.mixins" }""",
            "mixins.example.late.json" to """{ "package": "org.example.mod.late" }""",
            "fabric.mod.json" to """{ "mixins": ["mixins.example.json"] }""",
        )
        assertEquals(listOf("mixins.example.late.json"), MixinListingChecks.registeredConfigs(resources.keys, index(), resources::get))
    }

    @Test
    fun `initialisers that Mixin reads as constructor code fail at their lines`() {
        val problems = MixinInitialiserChecks.check(index())
        assertEquals(
            listOf("org/example/mod/mixins/Mixin_Initialised.java:7", "org/example/mod/mixins/Mixin_Initialised.java:9"),
            problems.map { "${it.file}:${it.line}" },
            problems.joinToString("\n") { it.format() },
        )
        assertTrue("first" in problems[0].message && "second" in problems[1].message, problems.joinToString("\n") { it.format() })
    }
}
