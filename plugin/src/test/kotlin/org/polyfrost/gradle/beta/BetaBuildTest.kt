package org.polyfrost.gradle.beta

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.features.beta.BetaBuild

class BetaBuildTest {
    @Test
    fun `only true turns a beta build on, and the gradle property wins over the environment`() {
        assertTrue(BetaBuild.enabled("true", null))
        assertTrue(BetaBuild.enabled(" TRUE ", null))
        assertTrue(BetaBuild.enabled(null, "true"))
        assertFalse(BetaBuild.enabled("false", "true"))
        assertFalse(BetaBuild.enabled("yes", null))
        assertFalse(BetaBuild.enabled("", null))
        assertFalse(BetaBuild.enabled(null, null))
    }

    @Test
    fun `a beta build version is a semver pre-release of the mod version`() {
        assertEquals("1.3.5-beta", BetaBuild.version("1.3.5", true))
        assertEquals("1.3.5", BetaBuild.version("1.3.5", false))
    }

    @Test
    fun `the build info resource is named after the mod and says whether it is a beta`() {
        assertEquals("polysprint-build.properties", BetaBuild.resourcePath("polysprint"))
        assertEquals("beta=true\nversion=1.3.5-beta\n", BetaBuild.properties(true, "1.3.5-beta"))
        assertEquals("beta=false\nversion=1.3.5\n", BetaBuild.properties(false, "1.3.5"))
    }

    @Test
    fun `the release problem names the rule and how to release instead`() {
        val text = BetaBuild.releaseProblem("1.3.5", PolyProperties(null, { null })).format()
        assertTrue(text.startsWith("[polyfrost:${BetaBuild.RULE}]"), text)
        assertTrue("-P${BetaBuild.PROPERTY}" in text && "POLYFROST_BETA" in text, text)
    }

    @Test
    fun `a namespaced release problem names the namespaced property and variable`() {
        val text = BetaBuild.releaseProblem("1.3.5", PolyProperties("acme", { null })).format()
        assertTrue("-Pacme.beta" in text && "ACME_BETA" in text && "-Pacme.publish.dryRun" in text, text)
    }
}
