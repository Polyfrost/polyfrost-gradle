package org.polyfrost.gradle.validation

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.validation.ClassScanner
import org.polyfrost.gradle.features.validation.LangChecks
import org.polyfrost.gradle.features.validation.LangFile
import org.polyfrost.gradle.features.validation.Problem
import org.polyfrost.gradle.features.validation.StringConstant
import org.polyfrost.gradle.features.validation.ValidationRules

class LangChecksTest {
    @TempDir
    lateinit var dir: File

    private val en = LangFile("src/main/resources/assets/example/lang/en_us.json", Fixtures.text("lang/en_us.json"))
    private val de = LangFile("src/main/resources/assets/example/lang/de_de.json", Fixtures.text("lang/de_de.json"))

    private fun strings() = ClassScanner.scan(listOf(Fixtures.compileClasses(dir))).strings

    private fun run(vararg files: LangFile): List<Problem> = LangChecks.check("example", files.toList(), strings())

    private fun keyOf(problem: Problem) = problem.message.substringAfter('"').substringBefore('"')

    @Test
    fun `the scanner collects ldc concat field and annotation strings`() {
        val strings = strings()
        val values = strings.map { it.value }.toSet()
        val expected = listOf("example.title", "example.mode.", "example.missing", "example.dynamic.", "example.label.annotated")
        assertTrue(values.containsAll(expected), values.toString())
        val missing = strings.first { it.value == "example.missing" }
        assertEquals("org/example/mod/client/Texts.java", missing.source)
        assertEquals(14, missing.line)
    }

    @Test
    fun `mod keys used in code but missing from en_us fail`() {
        val problems = Fixtures.only(run(en), ValidationRules.langMissingKey)
        assertEquals(listOf("example.label.annotated", "example.missing"), problems.map(::keyOf).sorted())
        assertTrue(problems.all { "en_us.json" in it.fix }, problems.joinToString { it.format() })
    }

    @Test
    fun `every mod key is missing when there is no en_us file`() {
        assertEquals(
            listOf("example.label.annotated", "example.missing", "example.title"),
            Fixtures.only(run(), ValidationRules.langMissingKey).map(::keyOf).sorted(),
        )
    }

    @Test
    fun `resource strings mark keys used but are never reported as missing`() {
        val resourceStrings = listOf(
            StringConstant("example.unused", "src/main/resources/assets/example/models/item/x.json", null),
            StringConstant("example.ct", "src/main/resources/fabric.mod.json", null),
            StringConstant("example.not.a.key", "src/main/resources/fabric.mod.json", null),
        )
        val problems = LangChecks.check("example", listOf(en), strings(), resourceStrings)
        assertEquals(emptyList<Problem>(), Fixtures.only(problems, ValidationRules.langUnusedKey))
        assertEquals(listOf("example.label.annotated", "example.missing"), Fixtures.only(problems, ValidationRules.langMissingKey).map(::keyOf).sorted())
    }

    @Test
    fun `file names with the mod prefix are not keys`() {
        val strings = listOf("example.ct", "example.accesswidener", "example.json", "example.mixins.json", "example.json.tmp").map { StringConstant(it, "A.java", 1) }
        assertEquals(emptyList<Problem>(), Fixtures.only(LangChecks.check("example", listOf(en), strings), ValidationRules.langMissingKey))
    }

    @Test
    fun `keys nothing uses are warnings`() {
        val problems = Fixtures.only(run(en), ValidationRules.langUnusedKey)
        assertEquals(listOf("example.unused"), problems.map(::keyOf))
        assertEquals(5, problems.single().line)
    }

    @Test
    fun `duplicate keys fail`() {
        val duplicate = LangFile("src/main/resources/assets/example/lang/en_us.json", Fixtures.text("lang/duplicate.json"))
        val problems = Fixtures.only(run(duplicate), ValidationRules.langDuplicateKey)
        assertEquals(1, problems.size)
        assertEquals(4, problems.single().line)
        assertTrue("line 2" in problems.single().message, problems.single().format())
    }

    @Test
    fun `locale keys missing from en_us are warnings`() {
        val problems = Fixtures.only(run(en, de), ValidationRules.langUnknownKey)
        assertEquals(1, problems.size)
        assertEquals(de.path, problems.single().file)
        assertEquals(3, problems.single().line)
    }
}
