package org.polyfrost.gradle.validation

import java.io.File
import javax.tools.ToolProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.features.validation.Problem

object Fixtures {
    private const val ROOT = "/org/polyfrost/gradle/validation/"

    fun file(path: String): File = File(requireNotNull(Fixtures::class.java.getResource(ROOT + path)) { "missing fixture $path" }.toURI())

    fun text(path: String): String = file(path).readText(Charsets.UTF_8)

    fun compileClasses(output: File, vararg roots: String = arrayOf("classes")): File {
        val sources = roots.flatMap { file(it).walkTopDown() }.filter { it.extension == "java" }
        val compiler = requireNotNull(ToolProvider.getSystemJavaCompiler()) { "tests need a JDK" }
        val args = listOf("-d", output.absolutePath, "-g") + sources.map { it.absolutePath }
        val result = compiler.run(null, null, null, *args.toTypedArray())
        check(result == 0) { "fixture classes failed to compile" }
        return output
    }

    fun only(problems: List<Problem>, rule: Rule): List<Problem> = problems.filter { it.rule == rule }

    fun assertRules(expected: List<Rule>, problems: List<Problem>) {
        assertEquals(expected.map { it.id }.sorted(), problems.map { it.rule.id }.sorted(), problems.joinToString("\n") { it.format() })
    }
}
