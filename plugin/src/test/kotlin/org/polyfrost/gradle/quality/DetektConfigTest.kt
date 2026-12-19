package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DetektConfigTest {
    private val functionPattern: Regex = run {
        val config = checkNotNull(javaClass.getResource("/org/polyfrost/gradle/quality/detekt.yml")).readText()
        Regex(checkNotNull(Regex("""functionPattern: '(.*)'""").find(config)).groupValues[1])
    }

    @Test
    fun `mixin members may use the prefix of a mod id with underscores`() {
        assertTrue(functionPattern.matches("`legacy_skin_layers\$attach`"))
    }
}
