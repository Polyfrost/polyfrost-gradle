package org.polyfrost.gradle.api

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.api.AbiClassNames

class AbiClassNamesTest {
    @TempDir
    lateinit var dir: File

    private fun touch(base: File, path: String) {
        base.resolve(path).apply { parentFile.mkdirs() }.writeBytes(byteArrayOf())
    }

    @Test
    fun `class files become dotted names with nested classes split by dots`() {
        assertEquals("org.polyfrost.polysprint.api.PolySprintApi", AbiClassNames.fromPath("org/polyfrost/polysprint/api/PolySprintApi.class"))
        assertEquals("org.example.Outer.Inner", AbiClassNames.fromPath("org/example/Outer\$Inner.class"))
        assertEquals("org.example.ApiKt", AbiClassNames.fromPath("org/example/ApiKt.class"))
    }

    @Test
    fun `metadata and non class entries are skipped`() {
        assertNull(AbiClassNames.fromPath("org/example/package-info.class"))
        assertNull(AbiClassNames.fromPath("module-info.class"))
        assertNull(AbiClassNames.fromPath("META-INF/versions/9/org/example/Api.class"))
        assertNull(AbiClassNames.fromPath("META-INF/example.kotlin_module"))
        assertNull(AbiClassNames.fromPath("org/example/Api.java"))
    }

    @Test
    fun `every class directory of the api source set is listed`() {
        val java = dir.resolve("java").apply { mkdirs() }
        val kotlin = dir.resolve("kotlin").apply { mkdirs() }
        touch(java, "org/example/api/JavaApi.class")
        touch(kotlin, "org/example/api/KotlinApi.class")
        touch(kotlin, "org/example/api/KotlinApi\$Companion.class")
        touch(kotlin, "META-INF/api.kotlin_module")
        val names = AbiClassNames.of(listOf(java, kotlin, dir.resolve("missing")))
        assertEquals(
            setOf("org.example.api.JavaApi", "org.example.api.KotlinApi", "org.example.api.KotlinApi.Companion"),
            names,
        )
    }

    @Test
    fun `an empty api excludes everything so main classes never reach the dump`() {
        assertEquals(setOf("**"), AbiClassNames.exclusions(emptySet()))
        assertEquals(emptySet<String>(), AbiClassNames.exclusions(setOf("org.example.Api")))
    }
}
