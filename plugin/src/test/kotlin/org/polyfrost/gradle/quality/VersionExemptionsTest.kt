package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.VersionExemptions

class VersionExemptionsTest {
    private val legacy: (String) -> Boolean = { it == "= 1.8.9" }
    private val modern: (String) -> Boolean = { it == "> 1.8.9" }

    @Test
    fun `classfile lint is off only on 1_8_9`() {
        assertEquals(listOf("-Xlint:all", "-Xlint:-classfile"), VersionExemptions.javacArgs(legacy))
        assertEquals(listOf("-Xlint:all"), VersionExemptions.javacArgs(modern))
    }

    @Test
    fun `nullability warnings stay warnings only on modern nodes`() {
        assertEquals(emptyList<String>(), VersionExemptions.kotlinArgs(legacy))
        assertEquals(
            listOf("-Xwarning-level=USELESS_ELVIS:disabled", "-Xwarning-level=SENSELESS_COMPARISON:disabled"),
            VersionExemptions.kotlinArgs(modern),
        )
    }
}
