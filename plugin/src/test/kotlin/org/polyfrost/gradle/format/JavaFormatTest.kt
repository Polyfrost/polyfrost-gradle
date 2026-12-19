package org.polyfrost.gradle.format

import com.diffplug.spotless.extra.glue.jdt.EclipseJdtFormatterStepImpl
import java.io.File
import java.util.Properties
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

    private val eclipse = EclipseJdtFormatterStepImpl(Properties().apply { load(JavaFormat.eclipseProperties().reader()) }, emptyMap())

    private fun format(text: String): String =
        JavaFormat.alignComments(JavaFormat.unprotect(eclipse.format(JavaFormat.protect(text), File("A.java"))))

    private val headerSplit = listOf(
        """
        class A {
            //? if >=26.3 {
            private void apply(Info ci) {
            //?} elif >1.8.9 {
            /*private void apply(Tracker tracker, Info ci) {
            *///?} else {
            /*private void apply(float delta, Info ci) {
            *///?}
                //? if >1.8.9 {
                if (!enabled || level == null) {
                //?} else
                //if (!enabled) {
                    free();
                    return;
                }

                //? if >=1.21.2 {
                //? if >=26.2 {
                render(target);
                //?} else {
                /*render(main());
                *///?}
                //?} elif >1.8.9 {
                /*update();
                render(tracker.partialTick(false));
                *///?} else {
                /*update();
                render(delta);
                *///?}
            }
        }
        """,
        """
        class A {
            //? if >=26.3 {
            /*private void apply(Info ci) {
            *///?} elif >1.8.9 {
            private void apply(Tracker tracker, Info ci) {
            //?} else {
            /*private void apply(float delta, Info ci) {
            *///?}
                //? if >1.8.9 {
                if (!enabled || level == null) {
                //?} else
                //if (!enabled) {
                    free();
                    return;
                }

                //? if >=1.21.2 {
                //? if >=26.2 {
                /*render(target);
                *///?} else {
                render(main());
                //?}
                //?} elif >1.8.9 {
                /*update();
                render(tracker.partialTick(false));
                *///?} else {
                /*update();
                render(delta);
                *///?}
            }
        }
        """,
        """
        class A {
            //? if >=26.3 {
            /*private void apply(Info ci) {
            *///?} elif >1.8.9 {
            /*private void apply(Tracker tracker, Info ci) {
            *///?} else {
            private void apply(float delta, Info ci) {
            //?}
                //? if >1.8.9 {
                /*if (!enabled || level == null) {
                *///?} else
                if (!enabled) {
                    free();
                    return;
                }

                //? if >=1.21.2 {
                /*//? if >=26.2 {
                /^render(target);
                ^///?} else {
                render(main());
                //?}
                *///?} elif >1.8.9 {
                /*update();
                render(tracker.partialTick(false));
                *///?} else {
                update();
                render(delta);
                //?}
            }
        }
        """,
    ).map { it.trimIndent() }

    @Test
    fun `stonecutter comments that split a method header keep the header indent on every branch`() {
        headerSplit.forEach { assertEquals(it, format(it)) }
    }

    @Test
    fun `stonecutter comments pushed into the method body move back to the header`() {
        val pushed = headerSplit[0].split('\n').toMutableList()
        for (i in 3..5) pushed[i] = "    " + pushed[i]
        assertEquals(headerSplit[0], format(pushed.joinToString("\n")))
    }

    @Test
    fun `stonecutter comments inside annotation arguments keep the argument indent on every branch`() {
        listOf(
            """
            class A {
                @Inject(
                        method = "render",
                        at = @At(
                                value = "INVOKE",
                                //? if >=26.3 {
                                target = "blit()V"
                                //?} else {
                                /*target = "outline()V"
                                *///?}
                        )
                )
                void m() {}
            }
            """,
            """
            class A {
                @Inject(
                        method = "render",
                        at = @At(
                                value = "INVOKE",
                                //? if >=26.3 {
                                /*target = "blit()V"
                                *///?} else {
                                target = "outline()V"
                                //?}
                        )
                )
                void m() {}
            }
            """,
        ).map { it.trimIndent() }.forEach { assertEquals(it, format(it)) }
    }
}
