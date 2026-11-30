package org.polyfrost.gradle.publish

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.publish.LenientVersion

class LenientVersionTest {
    private fun v(text: String): LenientVersion = checkNotNull(LenientVersion.parse(text)) { "$text did not parse" }

    @Test
    fun `numeric segments compare as numbers`() {
        assertTrue(v("1.10.0") > v("1.9.0"))
        assertTrue(v("3.10.2") > v("3.9.12"))
    }

    @Test
    fun `a pre-release sorts below its release`() {
        assertTrue(v("2.0.0.73-pre.12") < v("2.0.0.73"))
        assertTrue(v("1.0.0-alpha") < v("1.0.0"))
    }

    @Test
    fun `pre-release identifiers compare numerically when both are numbers`() {
        assertTrue(v("2.0.0.73-pre.12") > v("2.0.0.73-pre.2"))
        assertTrue(v("1.0.0-alpha") < v("1.0.0-beta"))
    }

    @Test
    fun `a four-part version sorts between its neighbours`() {
        assertTrue(v("2.0.0.73-pre.12") > v("2.0.0.72"))
        assertTrue(v("2.0.0.73-pre.12") < v("2.0.1"))
    }

    @Test
    fun `missing numeric segments count as zero`() {
        assertEquals(0, v("1.0").compareTo(v("1.0.0")))
    }

    @Test
    fun `build metadata is ignored for ordering`() {
        assertEquals(0, v("1.2.3+26.3").compareTo(v("1.2.3")))
    }

    @Test
    fun `only three-part versions count as semver`() {
        assertTrue(v("3.10.2").isSemver)
        assertTrue(v("1.0.0-rc.1").isSemver)
        assertFalse(v("2.0.0.73-pre.12").isSemver)
        assertFalse(v("1.0").isSemver)
    }

    @Test
    fun `text that is not a version does not parse`() {
        assertNull(LenientVersion.parse("next"))
        assertNull(LenientVersion.parse(""))
        assertNull(LenientVersion.parse("1..2"))
    }
}
