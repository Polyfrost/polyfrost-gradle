package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.VersionExemptions

class VersionExemptionsTest {
    private val legacy: (String) -> Boolean = { it == "= 1.8.9" }
    private val modern: (String) -> Boolean = { it == "> 1.8.9" }

    @Test
    fun `classfile and processing lint are off on every node`() {
        val expected = listOf("-Xlint:all", "-Xlint:-classfile", "-Xlint:-processing")
        assertEquals(expected, VersionExemptions.javacArgs(legacy))
        assertEquals(expected, VersionExemptions.javacArgs(modern))
    }

    @Test
    fun `nullability warnings stay warnings only on modern nodes`() {
        assertEquals(emptyList<String>(), VersionExemptions.kotlinArgs(legacy))
        assertEquals(
            listOf(
                "-Xwarning-level=USELESS_ELVIS:disabled",
                "-Xwarning-level=SENSELESS_COMPARISON:disabled",
                "-Xwarning-level=UNNECESSARY_SAFE_CALL:disabled",
            ),
            VersionExemptions.kotlinArgs(modern),
        )
    }
}
