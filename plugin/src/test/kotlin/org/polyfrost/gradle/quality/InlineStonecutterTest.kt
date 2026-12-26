package org.polyfrost.gradle.quality

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.quality.InlineStonecutter
import org.polyfrost.gradle.features.quality.SourceLanguage

class InlineStonecutterTest {
    private fun find(language: SourceLanguage, source: String): List<Int> = InlineStonecutter.find(source.trimIndent(), language).map { it.line }

    @Test
    fun `comments that share a line with code are found`() {
        val source = """
            foo(a/*? if >= 1.21 {*/, b/*?}*/)
            /*? if >= 1.21 {*/ foo() /*?}*/
            /*? if >= 1.21 {*//*foo()*//*?}*/
            foo(/*$ size {*/ 1 /*$}*/, /*~ if >= 1.21 'a' -> 'b' {*/ a /*~}*/)
            foo("a", /*? if >= 1.21 >>*/ "b")
            foo() //?}
        """
        assertEquals(listOf(1, 2, 3, 4, 5, 6), find(SourceLanguage.JAVA, source))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), find(SourceLanguage.KOTLIN, source))
    }

    @Test
    fun `comments on lines of their own are fine`() {
        val source = """
            //? if >= 1.21 {
            foo(); // a //? b
            //?} elif >= 1.20 {
            /*bar("/*? a {*/");
            *///?} else
            /*baz(); /* a */ */
            /*? if >= 1.21 {*/
            foo("//? if a");
            /*?}*/
            //~ if >= 1.21 'a' -> 'b'
            a();
        """
        assertEquals(emptyList<Int>(), find(SourceLanguage.KOTLIN, source))
    }

    @Test
    fun `comments in code for other versions are found`() {
        assertEquals(
            listOf(3),
            find(
                SourceLanguage.JAVA,
                """
                //? if >= 1.21 {
                /*foo();
                bar(/^? if >= 1.21.4 {^/a/^?}^/);
                *///?}
                """,
            ),
        )
        assertEquals(
            listOf(3),
            find(
                SourceLanguage.KOTLIN,
                """
                //? if >= 1.21 {
                /*foo()
                bar(/*? if >= 1.21.4 {*/a/*?}*/)
                *///?}
                """,
            ),
        )
        assertEquals(
            listOf(2),
            find(
                SourceLanguage.KOTLIN,
                """
                //? if >= 1.21
                /*bar(/^? if >= 1.21.4 {^/a/^?} else {^//^b^//^?}^/)*/
                """,
            ),
        )
    }
}
