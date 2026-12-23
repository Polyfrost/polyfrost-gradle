package org.polyfrost.gradle.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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

    @Test
    fun `matches versions against predicates like Fabric Loader`() {
        for ((predicate, version) in listOf(
            "1.21.1" to "1.21.1",
            "=1.8" to "1.8.0",
            "~26.1" to "26.1.2",
            "^1.8.0" to "1.9.0",
            "26.2.x" to "26.2",
            "26.2.x" to "26.2.1",
            ">=26.1 <=26.1.2" to "26.1.2",
            ">=26.4-alpha <26.5-alpha" to "26.4.1",
            "*" to "26.4",
            listOf("1.21.1", "~26.1") to "26.1.1",
            null to "1.21.1",
            "something else" to "1.21.1",
        )) {
            assertTrue(FabricVersions.matches(predicate, version), "$predicate should allow $version")
        }
        for ((predicate, version) in listOf(
            "1.21.1" to "1.21",
            "~26.1" to "26.2",
            "^1.8.0" to "2.0.0",
            "26.2.x" to "26.3",
            ">=26.1 <=26.1.2" to "26.2",
            ">1.21.1" to "1.21.1",
            listOf("1.21.1", "~26.1") to "1.21.11",
        )) {
            assertFalse(FabricVersions.matches(predicate, version), "$predicate should reject $version")
        }
    }
}
