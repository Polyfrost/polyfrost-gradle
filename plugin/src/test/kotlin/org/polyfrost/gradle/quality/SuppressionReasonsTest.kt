package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SuppressionReasons

class SuppressionReasonsTest {
    private fun java(source: String): List<Int> = SuppressionReasons.find(source.trimIndent(), SourceLanguage.JAVA).map { it.line }

    private fun kotlin(source: String): List<Int> = SuppressionReasons.find(source.trimIndent(), SourceLanguage.KOTLIN).map { it.line }

    @Test
    fun `java suppressions need a comment on the line above or at the end`() {
        val source = """
            class A {
                @SuppressWarnings("unchecked")
                void bare() {}

                // the cast is checked by isInstance above
                @SuppressWarnings("unchecked")
                void above() {}

                @SuppressWarnings("deprecation") // needed until 26.1 drops the old API
                void trailing() {}

                @java.lang.SuppressWarnings({
                    "a", // first reason
                    "b"
                })
                void inside() {}
            }
        """
        assertEquals(listOf(2), java(source))
    }

    @Test
    fun `findings quote the whole annotation`() {
        val source = """
            fun a(@Suppress(
                "UNUSED_PARAMETER"
            ) b: Int) = 1
        """
        assertEquals(listOf("""@Suppress( "UNUSED_PARAMETER" )"""), SuppressionReasons.find(source.trimIndent(), SourceLanguage.KOTLIN).map { it.text })
    }

    @Test
    fun `kotlin suppressions with use-site targets are checked`() {
        val source = """
            @file:Suppress("UnstableApiUsage")

            // Loom marks this API unstable but it is the only way in
            @file:Suppress("UnstableApiUsage")

            class A {
                @get:Suppress("UNCHECKED_CAST")
                val a: Int get() = 1

                @Suppress("UNCHECKED_CAST") /* erased generic from Gradle extras */
                val b = 2
            }
        """
        assertEquals(listOf(1, 7), kotlin(source))
    }

    @Test
    fun `comments that do not explain the suppression do not count`() {
        val source = """
            class A {
                void a() {} // unrelated trailing comment
                @SuppressWarnings("unused")
                void b() {}

                /** Docs for c. */
                @SuppressWarnings("unused")
                void c() {}

                //? if >= 26.1
                @SuppressWarnings("unused")
                void d() {}

                //
                @SuppressWarnings("unused")
                void e() {}
            }
        """
        assertEquals(listOf(3, 7, 11, 15), java(source))
    }

    @Test
    fun `mentions in comments and strings are ignored`() {
        val source = """
            class A {
                // @SuppressWarnings("x") does not cover mixin-lint
                String s = "@SuppressWarnings(\"x\")";
                /* @SuppressWarnings("y") */
            }
        """
        assertEquals(emptyList<Int>(), java(source))
    }

    @Test
    fun `stonecutter disabled code is checked too`() {
        val source = """
            class A {
                //? if < 26.1 {
                /*@SuppressWarnings("deprecation")
                void old() {}

                // the old API is all 1.21.11 has
                @SuppressWarnings("deprecation")
                void older() {}
                *///?}

                //? if < 1.21
                /*@SuppressWarnings("removal") void ancient() {}*/
            }
        """
        assertEquals(listOf(3, 12), java(source))
    }

    @Test
    fun `kotlin code in nested stonecutter comments is read`() {
        val source = """
            //? if >= 1.21 {
            /*//? if >= 1.21.4 {
            /^@Suppress("UNCHECKED_CAST")
            val a = 1
            ^///?}
            *///?}
        """
        assertEquals(listOf(3), kotlin(source))
    }
}
