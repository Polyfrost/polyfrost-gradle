package org.polyfrost.gradle.features.lifecycle

import org.polyfrost.gradle.Severity

object Summary {
    private val whitespace = Regex("\\s*\\R\\s*")

    fun lines(problems: List<Problem>): List<String> =
        problems.sortedWith(compareBy({ it.path }, { it.line }, { it.tool }, { it.rule })).map(::line)

    fun line(problem: Problem): String {
        val location = if (problem.line > 0) "${problem.path}:${problem.line}:" else "${problem.path}:"
        val message = oneLine(problem.message)
        val fix = oneLine(problem.fix)
        val tail = if (fix.isEmpty()) "" else " -> $fix"
        return "$location [${problem.tool}:${problem.rule}] $message$tail"
    }

    fun footer(problems: List<Problem>): String {
        if (problems.isEmpty()) return "No problems found."
        val errors = problems.count { it.severity == Severity.ERROR }
        val warnings = problems.size - errors
        return "${plural(problems.size, "problem")}: ${plural(errors, "error")}, ${plural(warnings, "warning")}."
    }

    private fun oneLine(text: String): String = text.trim().replace(whitespace, " ")

    private fun plural(count: Int, word: String) = if (count == 1) "1 $word" else "$count ${word}s"
}
