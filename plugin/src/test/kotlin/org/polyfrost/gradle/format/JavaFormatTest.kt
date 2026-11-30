package org.polyfrost.gradle.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.format.JavaFormat

class JavaFormatTest {
    private val source = listOf(
        "class A {",
        "    //? if >=1.21.2",
        "    @Shadow @Final private Pool pool;",
        "    //? if >=26.2 {",
        "    int a;",
        "    //?} else",
        "",
        "    /*int b;*/",
        "    void m(/*? if x {*/ int y /*?}*/) {}",
        "}",
    ).joinToString("\n")

    @Test
    fun `line scoped conditions and their next line are fenced off`() {
        val lines = JavaFormat.protect(source).split('\n')
        val fenced = lines.indices.filter { lines[it].trim() == "// ${JavaFormat.OFF_TAG}" }
        assertEquals(3, fenced.size, lines.joinToString("\n"))
        assertEquals(listOf("    //? if >=1.21.2", "    @Shadow @Final private Pool pool;", "// ${JavaFormat.ON_TAG}"), lines.subList(fenced[0] + 1, fenced[0] + 4))
        assertEquals(listOf("    //?} else", "", "    /*int b;*/", "// ${JavaFormat.ON_TAG}"), lines.subList(fenced[1] + 1, fenced[1] + 5))
        assertTrue("    //? if >=26.2 {" in lines && lines[lines.indexOf("    //? if >=26.2 {") - 1].trim() != "// ${JavaFormat.OFF_TAG}")
    }

    @Test
    fun `unprotect restores the input exactly`() {
        assertEquals(source, JavaFormat.unprotect(JavaFormat.protect(source)))
    }

    @Test
    fun `comments pushed off the indent grid follow the next line`() {
        val aligned = JavaFormat.alignComments(listOf("*///?}", "   //? if >= 26.3 {", "import a.B;", "      // odd", "    int c;").joinToString("\n"))
        assertEquals(listOf("*///?}", "//? if >= 26.3 {", "import a.B;", "    // odd", "    int c;"), aligned.split('\n'))
    }

    @Test
    fun `eclipse settings never wrap or join lines and turn comment formatting off`() {
        val properties = JavaFormat.eclipseProperties()
        listOf("lineSplit=1000", "join_wrapped_lines=false", "join_line_comments=false", "comment.format_line_comments=false", "comment.format_block_comments=false")
            .forEach { assertTrue("org.eclipse.jdt.core.formatter.$it" in properties, it) }
    }
}
