package org.polyfrost.gradle.publish

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.publish.ReleaseType
import org.polyfrost.gradle.features.publish.ReleaseTypes

class ReleaseTypesTest {
    @Test
    fun `a plain version is stable, even with build metadata`() {
        assertEquals(ReleaseType.STABLE, ReleaseTypes.of("2.2.1"))
        assertEquals(ReleaseType.STABLE, ReleaseTypes.of("2.2.1+1.21.11"))
    }

    @Test
    fun `alpha tags upload as alpha and every other pre-release as beta`() {
        assertEquals(ReleaseType.ALPHA, ReleaseTypes.of("2.3.0-alpha.1"))
        assertEquals(ReleaseType.ALPHA, ReleaseTypes.of("2.3.0-ALPHA"))
        assertEquals(ReleaseType.BETA, ReleaseTypes.of("2.3.0-beta.2"))
        assertEquals(ReleaseType.BETA, ReleaseTypes.of("2.3.0-rc.1"))
        assertEquals(ReleaseType.BETA, ReleaseTypes.of("2.3.0-pre1+26.3"))
    }

    @Test
    fun `a hyphen in the build metadata is not a pre-release`() {
        assertEquals(ReleaseType.STABLE, ReleaseTypes.of("2.2.1+1.21.11-fabric"))
    }
}
