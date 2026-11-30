package org.polyfrost.gradle.validation

import java.io.StringReader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.validation.LoaderEntries
import org.polyfrost.gradle.features.validation.MixinConfigChecks
import org.polyfrost.gradle.features.validation.ModJsonFilter
import org.polyfrost.gradle.features.validation.ModJsonTransform
import org.polyfrost.gradle.features.validation.StrictJson
import org.polyfrost.gradle.features.validation.ValidationRules

class ModJsonTransformTest {
    private val source = Fixtures.text("modjson/valid.json")

    private val entries = mapOf(
        "ornithe" to LoaderEntries(
            mixins = listOf("mixins.example.client.json", "mixins.example.soundfix.json"),
            depends = mapOf("osl" to ">=0.16.0"),
            accessWidener = true,
        ),
        "fabric" to LoaderEntries(depends = mapOf("fabric-api" to "*")),
    )

    @Suppress("UNCHECKED_CAST")
    private fun depends(json: String) = (StrictJson.parse(json).value as Map<String, Any?>)["depends"] as Map<String, Any?>

    private fun root(json: String) = StrictJson.parse(json).value as Map<*, *>

    @Test
    fun `other loaders lose their mixins depends and access widener`() {
        val plan = ModJsonTransform.plan("fabric", entries)
        val out = ModJsonTransform.apply(source, plan)
        assertEquals(listOf("mixins.example.json"), MixinConfigChecks.configsOf(StrictJson.parse(out).value))
        assertFalse("osl" in depends(out))
        assertFalse("accessWidener" in root(out))
        assertEquals(">=0.141.6+1.21.11", depends(out)["fabric-api"])
        assertEquals(setOf("mixins.example.client.json", "mixins.example.soundfix.json", "example.ct"), ModJsonTransform.excludedFiles(source, plan))
    }

    @Test
    fun `the owning loader keeps its entries and gains the missing ones`() {
        val plan = ModJsonTransform.plan("ornithe", entries)
        val out = ModJsonTransform.apply(source, plan)
        assertEquals(
            listOf("mixins.example.json", "mixins.example.client.json", "mixins.example.soundfix.json"),
            MixinConfigChecks.configsOf(StrictJson.parse(out).value),
        )
        assertEquals(">=0.16.0", depends(out)["osl"])
        assertFalse("fabric-api" in depends(out))
        assertEquals("example.ct", root(out)["accessWidener"])
        assertEquals(emptySet<String>(), ModJsonTransform.excludedFiles(source, plan))
    }

    @Test
    fun `an entry owned by both loaders is never stripped`() {
        val both = mapOf(
            "ornithe" to LoaderEntries(mixins = listOf("mixins.example.client.json")),
            "fabric" to LoaderEntries(mixins = listOf("mixins.example.client.json")),
        )
        val out = ModJsonTransform.apply(source, ModJsonTransform.plan("fabric", both))
        assertTrue("mixins.example.client.json" in MixinConfigChecks.configsOf(StrictJson.parse(out).value))
    }

    @Test
    fun `no dsl entries leave the file byte for byte`() {
        assertSame(source, ModJsonTransform.apply(source, ModJsonTransform.plan("fabric", emptyMap())))
    }

    @Test
    fun `unknown loader names are rejected with the rule fix`() {
        val error = ModJsonTransform.loaderError(setOf("fabric", "quilt"))
        assertTrue(error != null && "quilt" in error && ValidationRules.modJsonLoader.fix in error, error)
        assertEquals(null, ModJsonTransform.loaderError(setOf("fabric", "ornithe", "neoforge", "forge")))
    }

    @Test
    fun `the copy filter applies an encoded plan`() {
        val filter = ModJsonFilter(StringReader(source))
        filter.plan = ModJsonTransform.encode(ModJsonTransform.plan("fabric", entries))
        val out = filter.readText()
        assertEquals(listOf("mixins.example.json"), MixinConfigChecks.configsOf(StrictJson.parse(out).value))
    }
}
