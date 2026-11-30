package org.polyfrost.gradle.loader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.loader.MavenRanges

class MavenRangesTest {
    @Test
    fun `the catalog's minecraft ranges become maven ranges`() {
        assertEquals("[1.21.1]", MavenRanges.fromFabric("1.21.1"))
        assertEquals("[1.21.7,1.21.8]", MavenRanges.fromFabric(">=1.21.7 <=1.21.8"))
        assertEquals("[26.1,26.2)", MavenRanges.fromFabric("~26.1"))
    }

    @Test
    fun `open bounds stay open`() {
        assertEquals("[1.8.0,)", MavenRanges.fromFabric(">=1.8.0"))
        assertEquals("(1.0,)", MavenRanges.fromFabric(">1.0"))
        assertEquals("(,2.0)", MavenRanges.fromFabric("<2.0"))
        assertEquals(MavenRanges.ANY, MavenRanges.fromFabric("*"))
    }

    @Test
    fun `caret and wildcard bump the right part`() {
        assertEquals("[1.2.3,2)", MavenRanges.fromFabric("^1.2.3"))
        assertEquals("[1.21,1.22)", MavenRanges.fromFabric("1.21.x"))
        assertEquals("[1.21.4,1.22)", MavenRanges.fromFabric("~1.21.4"))
    }

    @Test
    fun `alternatives become a union`() {
        assertEquals("[1.21.4],[1.21.5]", MavenRanges.fromFabric("1.21.4 || 1.21.5"))
        assertEquals("[1.21.4],[1.21.5]", MavenRanges.fromFabric(listOf("1.21.4", "1.21.5")))
        assertEquals(MavenRanges.ANY, MavenRanges.fromFabric(listOf("1.21.4", "*")))
    }

    @Test
    fun `text that is not a fabric predicate is rejected`() {
        assertNull(MavenRanges.fromFabric("[1.0,2.0)"))
        assertNull(MavenRanges.fromFabric("1.0 ||"))
        assertNull(MavenRanges.fromFabric(emptyList()))
    }
}
