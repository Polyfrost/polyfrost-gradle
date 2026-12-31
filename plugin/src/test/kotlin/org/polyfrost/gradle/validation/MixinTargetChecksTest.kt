package org.polyfrost.gradle.validation

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.features.validation.ClassScanner
import org.polyfrost.gradle.features.validation.MixinTargetChecks
import org.polyfrost.gradle.features.validation.ValidationRules

class MixinTargetChecksTest {
    @TempDir
    lateinit var dir: File

    private fun index() = ClassScanner.scan(listOf(Fixtures.compileClasses(dir, "classes", "targets")))

    private fun check() = MixinTargetChecks.check(index()) { path -> dir.resolve(path).takeIf(File::isFile)?.inputStream() }
        .filter { "Mixin_Targets" in it.file }

    private fun handlers(rule: Rule) = Fixtures.only(check(), rule).map { Regex("""\b(?:good|bad)\w+""").find(it.message)?.value }

    @Test
    fun `injectors that match nothing fail`() {
        assertEquals(listOf("badMethod", "badCall", "badOrdinal", "badOpcode"), handlers(ValidationRules.mixinTarget))
    }

    @Test
    fun `an overloaded method without a descriptor fails`() {
        assertEquals(listOf("badOverload"), handlers(ValidationRules.mixinAmbiguousTarget))
    }
}
