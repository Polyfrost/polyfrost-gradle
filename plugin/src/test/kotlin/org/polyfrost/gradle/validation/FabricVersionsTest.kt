package org.polyfrost.gradle.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.validation.FabricVersions

class FabricVersionsTest {
    @Test
    fun `compares semver ignoring build metadata`() {
        assertTrue(FabricVersions.compare("1.8.0", "1.7.9") > 0)
        assertTrue(FabricVersions.compare("1.10.0", "1.9.1") > 0)
        assertEquals(0, FabricVersions.compare("0.141.6+1.21.11", "0.141.6"))
        assertTrue(FabricVersions.compare("1.0.0-beta.2", "1.0.0") < 0)
        assertTrue(FabricVersions.compare("1.0.0-beta.10", "1.0.0-beta.2") > 0)
        assertEquals(0, FabricVersions.compare("1.8", "1.8.0"))
    }

    @Test
    fun `finds the lower bound of a predicate`() {
        assertEquals("1.8.0", FabricVersions.lowerBound(">=1.8.0"))
        assertEquals("1.8.0", FabricVersions.lowerBound("^1.8.0"))
        assertEquals("1.8.0", FabricVersions.lowerBound("1.8.0"))
        assertEquals("1.8", FabricVersions.lowerBound("1.8.x"))
        assertEquals("1.9.0", FabricVersions.lowerBound(">=1.8.0 >1.9.0 <2.0.0"))
        assertEquals("1.0.0", FabricVersions.lowerBound(listOf(">=1.2.0", ">=1.0.0 <1.2.0")))
        assertNull(FabricVersions.lowerBound("*"))
        assertNull(FabricVersions.lowerBound("<1.9.0"))
        assertNull(FabricVersions.lowerBound(listOf(">=1.2.0", "*")))
    }
}
