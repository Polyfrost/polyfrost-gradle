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
    fun `eclipse re-indents but never splits the line a line scoped condition applies to`() {
        assertEquals(source, format(source.replace("    @Shadow", "        @Shadow")))
    }

    @Test
    fun `unprotect restores the input exactly`() {
        assertEquals(source, JavaFormat.unprotect(JavaFormat.protect(source)))
    }

    @Test
    fun `comments pushed off the indent grid follow the next line`() {
        val aligned = JavaFormat.alignComments(listOf("*///?}", "   //? if >= 26.3 {", "import a.B;", "      // odd", "    int c;").joinToString("\n"))
        assertEquals(listOf("*///?}", "//? if >= 26.3 {", "import a.B;", "    // odd", "    int c;"), aligned.split('\n'))
        assertEquals("    //? if 1.8.9\n    //a();\n    b();", JavaFormat.alignComments("  //? if 1.8.9\n  //a();\n    b();"))
    }

    @Test
    fun `eclipse settings never wrap or join lines and turn comment formatting off`() {
        val properties = JavaFormat.eclipseProperties()
        listOf("lineSplit=1000", "join_wrapped_lines=false", "join_line_comments=false", "comment.format_line_comments=false", "comment.format_block_comments=false")
            .forEach { assertTrue("org.eclipse.jdt.core.formatter.$it" in properties, it) }
    }

    @Test
    fun `eclipse puts annotations on lines of their own and removes blank lines at the edges of bodies`() {
        val before = """
            @Mixin(A.class) abstract class AMixin {

                @Shadow @Final private int a;


                @Unique public @Nullable String b(@Local(ordinal = 1) int c) {

                    if (c == 1) {

                        return null;

                    }


                    return "";

                }

            }
        """.trimIndent()
        val after = """
            @Mixin(A.class)
            abstract class AMixin {
                @Shadow
                @Final
                private int a;

                @Unique
                public @Nullable String b(@Local(ordinal = 1) int c) {
                    if (c == 1) {
                        return null;
                    }

                    return "";
                }
            }
        """.trimIndent()
        assertEquals(after, format(before).trimEnd())
    }

    @Test
    fun `eclipse keeps a class header split by a line scoped condition on its lines`() {
        val header = listOf(
            "public class A",
            "    //? if >=1.21.4",
            "    implements B, C",
            "{",
            "    int a;",
            "}",
        ).joinToString("\n")
        assertEquals(header.lines().map(String::trim), format(header).lines().map(String::trim))
    }

    @Test
    fun `a commented out block right after another one stays at the top level`() {
        val imports = listOf(
            "package a;",
            "",
            "//? if >1.8.9",
            "import a.B;",
            "import a.C;",
            "//? if =1.8.9 {",
            "/*import a.D;",
            "import a.E;",
            "*///?}",
            "//? if >1.21.5 && <26.1 {",
            "/*import a.F;",
            "import a.G;",
            "*///?}",
            "//? if >=26.1 {",
            "import a.H;",
            "//?}",
            "",
            "class A {",
            "}",
        ).joinToString("\n")
        assertEquals(imports, format(imports))
    }

    @Test
    fun `a commented out block at the start of a body keeps the body indent`() {
        val body = listOf(
            "class A {",
            "    //? if >=26.3 {",
            "    void apply(int a) {",
            "    //?} else {",
            "    /*void apply(long a) {",
            "    *///?}",
            "        //? if <26.1 {",
            "        /*foo();",
            "        *///?}",
            "        bar();",
            "    }",
            "}",
        ).joinToString("\n")
        assertEquals(body, format(body))
    }

    @Test
    fun `a commented out block after a javadoc keeps the indent of the class it annotates`() {
        val header = listOf(
            "/**",
            " * Docs.",
            " */",
            "//? if <26.3 && >1.8.9 {",
            "/*@Mixin(A.class)",
            "*///?} elif =1.8.9 {",
            "/*@Mixin(B.class)",
            "*///?}",
            "public class A {",
            "}",
        ).joinToString("\n")
        assertEquals(header, format(header))
    }

    @Test
    fun `commented out blocks with no code after them keep the indent of the block before`() {
        val disabled = listOf(
            "package a;",
            "",
            "//? if <26.3 {",
            "/*import a.B;",
            "*///?}",
            "",
            "//? if <26.3 {",
            "/*@Mixin(B.class)",
            "class A {",
            "*///?}",
            "//? if <26.3 {",
            "/*void m() {",
            "}",
            "}",
            "*///?}",
        ).joinToString("\n")
        assertEquals(disabled, format(disabled))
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

    @Test
    fun `lines next to line scoped stonecutter comments and closers follow the indent of their neighbors`() {
        val expected = """
            @Mixin(
                    //? if >=26.2 {
                    value = Hud.class,
                    //?} else {
                    /*value = Gui.class,
                    *///?}
                    priority = 1500
            )
            class A {
                private boolean replace(
                        Graphics graphics,
                        //? if >=1.21.6 {
                        //~ if >=26.4 'RenderPipeline' -> 'GuiPipeline'
                        RenderPipeline pipeline,
                        //?}
                        //? if >=1.21.11 {
                        Identifier sprite,
                        //?} else {
                        /*ResourceLocation sprite,
                        *///?}
                        int x, int y, int width, int height) {
                    return true;
                }
            }
        """.trimIndent()
        val shifted = expected.split('\n').mapIndexed { i, line -> if (i in listOf(6, 12, 13, 14, 20)) "    $line" else line }
        assertEquals(expected, format(shifted.joinToString("\n")))
        assertEquals(expected, format(expected))
    }
}
