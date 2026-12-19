package org.polyfrost.gradle.test

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.test.TestPlatform
import org.polyfrost.gradle.features.test.TestSources

class TestSourcesTest {
    private val bootstrap = "org/polyfrost/gradle/test/TestBootstrap.java"
    private val mixinTest = "org/polyfrost/gradle/test/MixinTest.java"

    @Test
    fun `fabric bootstrap detects the version and boots the registries`() {
        val text = TestSources.testJava(TestPlatform.FABRIC).getValue(bootstrap)
        assertTrue("import net.minecraft.server.Bootstrap;" in text, text)
        assertTrue(text.indexOf("SharedConstants.tryDetectVersion();") < text.indexOf("Bootstrap.bootStrap();"), text)
        assertFalse("ornithemc" in text, text)
    }

    @Test
    fun `ornithe bootstrap runs the osl init entrypoints before the bootstrap`() {
        val text = TestSources.testJava(TestPlatform.ORNITHE).getValue(bootstrap)
        assertTrue("import net.minecraft.server.Bootstrap;" in text, text)
        assertTrue("invokeEntrypoints(" in text && "ModInitializer.ENTRYPOINT_KEY" in text, text)
        assertTrue(text.indexOf("invokeOslEntrypoints();") < text.indexOf("Bootstrap.bootStrap();"), text)
        assertFalse("SharedConstants" in text, text)
    }

    @Test
    fun `mixin test turns off refmap remapping before the audit`() {
        val text = TestSources.testJava(TestPlatform.FABRIC).getValue(mixinTest)
        val remap = text.indexOf("environment.setOption(Option.REFMAP_REMAP, false);")
        val audit = text.indexOf("environment.audit();")
        assertTrue(remap in 0 until audit, text)
        assertTrue("TestBootstrap.run();" in text, text)
    }

    @Test
    fun `the generated test sources are the bootstrap and the mixin test`() {
        assertEquals(setOf(bootstrap, mixinTest), TestSources.testJava(TestPlatform.FABRIC).keys)
    }

    @Test
    fun `the log4j stub is a test resource on ornithe only`() {
        assertEquals(
            mapOf("log4j2.xml" to "<Configuration/>\n"),
            TestSources.testResources(TestPlatform.ORNITHE),
        )
        assertEquals(emptyMap<String, String>(), TestSources.testResources(TestPlatform.FABRIC))
    }

    @Test
    fun `smoke mod json names the generated entrypoint`() {
        val json = JsonParser.parseString(TestSources.smokeResources().getValue("fabric.mod.json")).asJsonObject
        assertEquals(TestSources.SMOKE_MOD_ID, json["id"].asString)
        assertEquals("client", json["environment"].asString)
        assertEquals(TestSources.SMOKE_ENTRYPOINT, json["entrypoints"].asJsonObject["client"].asJsonArray[0].asString)
        val source = TestSources.smokeJava().getValue("org/polyfrost/gradle/smoke/PolyfrostSmoke.java")
        assertTrue("class PolyfrostSmoke implements ClientModInitializer" in source, source)
        assertTrue("MixinEnvironment.getCurrentEnvironment().audit();" in source, source)
    }

    @Test
    fun `generated sources carry no comments and import every name`() {
        val sources = TestSources.testJava(TestPlatform.FABRIC).values +
            TestSources.testJava(TestPlatform.ORNITHE).values +
            TestSources.smokeJava().values
        sources.forEach { text ->
            assertFalse(text.lines().any { it.trim().startsWith("//") || "/*" in it }, text)
            assertTrue("@Generated(\"polyfrost-gradle\")" in text, text)
            val body = text.lines()
                .filterNot { it.startsWith("import ") || it.startsWith("package ") }
                .joinToString("\n")
                .replace(Regex("\"(\\\\.|[^\"\\\\])*\""), "\"\"")
            assertFalse(Regex("""\b(net|org|java|javax)\.[a-z]+\.""").containsMatchIn(body), body)
        }
    }
}
