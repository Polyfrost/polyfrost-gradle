package org.polyfrost.gradle.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.test.TestPlatform

class TestPlatformTest {
    @Test
    fun `fabric nodes with mojang mappings use the modern bootstrap`() {
        assertEquals(TestPlatform.FABRIC, TestPlatform.of("fabric", "1.21.1"))
        assertEquals(TestPlatform.FABRIC, TestPlatform.of("fabric", "1.21.11"))
        assertEquals(TestPlatform.FABRIC, TestPlatform.of("fabric", "26.3"))
    }

    @Test
    fun `fabric before mojang mappings is unsupported`() {
        assertNull(TestPlatform.of("fabric", "1.12.2"))
    }

    @Test
    fun `ornithe is supported on 1_8_9 only`() {
        assertEquals(TestPlatform.ORNITHE, TestPlatform.of("ornithe", "1.8.9"))
        assertNull(TestPlatform.of("ornithe", "1.12.2"))
    }

    @Test
    fun `other loaders are unsupported`() {
        assertNull(TestPlatform.of("neoforge", "1.21.11"))
        assertNull(TestPlatform.of("forge", "1.8.9"))
    }

    @Test
    fun `the unsupported message names the loader and how to turn the feature off`() {
        val message = TestPlatform.unsupportedTests("neoforge", "1.21.11")
        assertTrue("not supported on neoforge yet (Minecraft 1.21.11)" in message, message)
        assertTrue("tests { mixinTest = false }" in message, message)
        val smoke = TestPlatform.unsupportedSmoke("prodSmokeTest", "forge", "1.8.9")
        assertTrue("prodSmokeTest is not supported on forge yet" in smoke, smoke)
    }

    @Test
    fun `only ornithe gets the log4j stub`() {
        assertTrue(TestPlatform.ORNITHE.log4jStub)
        assertEquals(false, TestPlatform.FABRIC.log4jStub)
    }
}
