package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.DetektConfigTask

class DetektConfigTest {
    private val config = DetektConfigTask.text()

    private val functionPattern = Regex(checkNotNull(Regex("""functionPattern: '(.*)'""").find(config)).groupValues[1])

    @Test
    fun `mixin members may use the prefix of a mod id with underscores`() {
        assertTrue(functionPattern.matches("`legacy_skin_layers\$attach`"))
    }

    @Test
    fun `every assertion that JUnit also has as a Kotlin function is forbidden in its Java form`() {
        val kotlin = Class.forName("org.junit.jupiter.api.AssertionsKt").methods.map { it.name }
        val java = Assertions::class.java.methods.filter { it.declaringClass == Assertions::class.java }.map { it.name }
        val forbidden = Regex("""value: 'org\.junit\.jupiter\.api\.Assertions\.(\w+)'""").findAll(config).map { it.groupValues[1] }

        assertEquals(kotlin.intersect(java.toSet()).sorted(), forbidden.toList())
    }
}
