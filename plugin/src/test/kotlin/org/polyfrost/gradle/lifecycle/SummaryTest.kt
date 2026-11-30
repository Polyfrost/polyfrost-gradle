package org.polyfrost.gradle.lifecycle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.Summary

class SummaryTest {
    private fun problem(path: String, line: Int, message: String = "Bad thing.", fix: String = "Do the good thing.") =
        Problem(path, line, "polyfrost", "validation.json-syntax", Severity.WARNING, message, fix)

    @Test
    fun `each problem is one line with path, line, tool, rule, message and fix`() {
        val lines = Summary.lines(listOf(problem("src/main/kotlin/A.kt", 12)))
        assertEquals(
            listOf("src/main/kotlin/A.kt:12: [polyfrost:validation.json-syntax] Bad thing. -> Do the good thing."),
            lines,
        )
    }

    @Test
    fun `problems are sorted by path and line`() {
        val lines = Summary.lines(listOf(problem("b.kt", 1), problem("a.kt", 30), problem("a.kt", 4)))
        assertEquals(listOf("a.kt:4:", "a.kt:30:", "b.kt:1:"), lines.map { it.substringBefore(" ") })
    }

    @Test
    fun `multi-line messages and fixes collapse onto one line`() {
        val lines = Summary.lines(listOf(problem("a.kt", 3, message = "First.\r\n  Second.", fix = "One.\nTwo.")))
        assertEquals(listOf("a.kt:3: [polyfrost:validation.json-syntax] First. Second. -> One. Two."), lines)
    }

    @Test
    fun `a problem without a line leaves the line number out`() {
        val lines = Summary.lines(listOf(problem(".editorconfig", 0)))
        assertEquals(listOf(".editorconfig: [polyfrost:validation.json-syntax] Bad thing. -> Do the good thing."), lines)
    }

    @Test
    fun `a problem without a fix leaves the arrow out`() {
        val lines = Summary.lines(listOf(problem("a.kt", 2, fix = " ")))
        assertEquals(listOf("a.kt:2: [polyfrost:validation.json-syntax] Bad thing."), lines)
    }

    @Test
    fun `the footer counts errors and warnings`() {
        val problems = listOf(problem("a.kt", 1), problem("a.kt", 2).copy(severity = Severity.ERROR))
        assertEquals("2 problems: 1 error, 1 warning.", Summary.footer(problems))
        assertEquals("No problems found.", Summary.footer(emptyList()))
    }
}
