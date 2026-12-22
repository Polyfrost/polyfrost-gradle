package org.polyfrost.gradle.lifecycle

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.lifecycle.SpotlessProblems

class SpotlessProblemsTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `each dirty file becomes one problem at its first changed line`() {
        dir.resolve("src/A.kt").apply { parentFile.mkdirs() }.writeText("package a\r\n\r\nval x=1\r\n")
        dir.resolve("clean/src/A.kt").apply { parentFile.mkdirs() }.writeText("package a\n\nval x = 1\n")
        val problem = SpotlessProblems.find(dir, dir.resolve("clean")).single()
        assertEquals("src/A.kt", problem.path)
        assertEquals(3, problem.line)
        assertEquals(SpotlessProblems.RULE, problem.rule)
    }

    @Test
    fun `a file spotlessApply fixed in the same build is no problem`() {
        for (tree in listOf("src/A.kt", "clean/src/A.kt")) dir.resolve(tree).apply { parentFile.mkdirs() }.writeText("val x = 1\n")
        assertEquals(0, SpotlessProblems.find(dir, dir.resolve("clean")).size)
    }

    @Test
    fun `no clean directory means no problems`() {
        assertEquals(0, SpotlessProblems.find(dir, dir.resolve("missing")).size)
    }
}
