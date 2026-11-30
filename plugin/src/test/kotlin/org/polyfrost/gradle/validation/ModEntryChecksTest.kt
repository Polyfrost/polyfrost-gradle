package org.polyfrost.gradle.validation

import java.io.File
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.polyfrost.gradle.features.validation.ModEntryChecks
import org.polyfrost.gradle.features.validation.ValidationRules

class ModEntryChecksTest {
    @TempDir
    lateinit var dir: Path

    private fun writeClass(name: String, annotation: String?, modId: String?) {
        val writer = ClassWriter(0)
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null)
        if (annotation != null) {
            val visitor = writer.visitAnnotation(annotation, true)
            if (modId != null) visitor.visit("value", modId)
            visitor.visitEnd()
        }
        writer.visitEnd()
        File(dir.toFile(), "$name.class").apply { parentFile.mkdirs() }.writeBytes(writer.toByteArray())
    }

    private val neoforge = ModEntryChecks.annotations.getValue("neoforge")

    @Test
    fun `a class annotated with the mod id passes`() {
        writeClass("org/example/ExampleNeoForge", neoforge, "example")
        writeClass("org/example/Other", null, null)
        val entries = ModEntryChecks.entries(listOf(dir.toFile()), neoforge)
        assertEquals(listOf(ModEntryChecks.Entry("org/example/ExampleNeoForge", "example")), entries)
        assertEquals(emptyList<Any>(), ModEntryChecks.check(entries, "example", "neoforge"))
    }

    @Test
    fun `no entry class fails with the rule`() {
        writeClass("org/example/Other", null, null)
        val problems = ModEntryChecks.check(ModEntryChecks.entries(listOf(dir.toFile()), neoforge), "example", "neoforge")
        assertEquals(ValidationRules.modEntry, problems.single().rule)
    }

    @Test
    fun `an entry with another id or the other loader's annotation does not count`() {
        writeClass("org/example/Wrong", neoforge, "other")
        writeClass("org/example/ForgeEntry", ModEntryChecks.annotations.getValue("forge"), "example")
        val problems = ModEntryChecks.check(ModEntryChecks.entries(listOf(dir.toFile()), neoforge), "example", "neoforge")
        assertTrue("org.example.Wrong (\"other\")" in problems.single().message, problems.single().message)
    }
}
