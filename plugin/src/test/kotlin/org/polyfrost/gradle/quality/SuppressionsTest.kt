package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.Suppressions

class SuppressionsTest {
    private fun kotlin(source: String) = Suppressions.lines(source.trimIndent(), SourceLanguage.KOTLIN, "Rule")

    @Test
    fun `a kotlin declaration ends with its braces or its last line`() {
        val source = """
            @Suppress("Other", "Rule") // why
            @JvmField
            val a = foo(
                1,
            )
                .bar()
            val b = 1

            @Suppress("Rule")
            fun c() {
                if (x) {
                }
            }
            val d by lazy { @Suppress("Rule") call() }
            @Suppress("Rule")
            fun e(): Int =
                1
            val f = "@Suppress(\"Rule\")"
        """
        assertEquals(listOf(1..6, 9..13, 14..14, 15..17), kotlin(source))
    }

    @Test
    fun `a file annotation covers the whole file`() {
        assertEquals(listOf(1..3), kotlin("@file:Suppress(\"Rule\")\npackage a\nval b = 1"))
    }

    @Test
    fun `a java declaration ends with its braces or a semicolon`() {
        val source = """
            class A {
                @SuppressWarnings({"Rule"})
                private final int a =
                    1;
                @SuppressWarnings("Rule")
                void b() { if (x) { } }
                int c;
            }
        """
        assertEquals(listOf(2..4, 5..6), Suppressions.lines(source.trimIndent(), SourceLanguage.JAVA, "Rule"))
    }
}
