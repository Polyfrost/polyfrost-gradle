package org.polyfrost.gradle

import org.gradle.api.JavaVersion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class JavaLevelsTest {
    @Test
    fun `each minecraft version maps to the java level it needs`() {
        val expected = mapOf(
            "1.8.9" to JavaVersion.VERSION_25,
            "1.16.5" to JavaVersion.VERSION_25,
            "1.17.1" to JavaVersion.VERSION_16,
            "1.18" to JavaVersion.VERSION_17,
            "1.20.4" to JavaVersion.VERSION_17,
            "1.20.5" to JavaVersion.VERSION_21,
            "1.21.1" to JavaVersion.VERSION_21,
            "1.21.11" to JavaVersion.VERSION_21,
            "26.1" to JavaVersion.VERSION_25,
            "26.3" to JavaVersion.VERSION_25,
        )
        for ((version, java) in expected) assertEquals(java, JavaLevels.forMinecraft(version), version)
    }

    @Test
    fun `version comparison is numeric per segment`() {
        assertEquals(true, McVersions.compare("1.21.10", "1.21.9") > 0)
        assertEquals(true, McVersions.compare("26.1", "1.21.11") > 0)
        assertEquals(0, McVersions.compare("1.21", "1.21.0"))
    }
}
