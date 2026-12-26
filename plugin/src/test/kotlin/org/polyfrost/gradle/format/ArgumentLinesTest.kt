package org.polyfrost.gradle.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.format.ArgumentLines
import org.polyfrost.gradle.features.quality.SourceLanguage

class ArgumentLinesTest {
    // the formatters after this step set the indent
    private fun check(language: SourceLanguage, before: String, after: String = before) {
        fun lines(text: String) = text.trimIndent().lines().joinToString("\n") { it.trim() }
        assertEquals(lines(after), lines(ArgumentLines.split(before.trimIndent(), language)))
        assertEquals(lines(after), lines(ArgumentLines.split(after.trimIndent(), language)))
    }

    @Test
    fun `kotlin lists that mix both styles get one per line`() = check(
        SourceLanguage.KOTLIN,
        """
        fun draw(x: Int, y: Int,
            scales: Map<String, Int>, block: (Int, Int) -> Unit) {
            draw("a, (b", x, // the x
                y, listOf(1, 2)) { it, b -> }
            text(
                "${'$'}{a(1, 2)}", 'x', x < y,
                y,
            )
            run(1, 2,
                {
                    a(1, 2)
                })
        }
        """,
        """
        fun draw(
            x: Int,
            y: Int,
            scales: Map<String, Int>,
            block: (Int, Int) -> Unit
        ) {
            draw(
                "a, (b",
                x, // the x
                y,
                listOf(1, 2)
            ) { it, b -> }
            text(
                "${'$'}{a(1, 2)}",
                'x',
                x < y,
                y,
            )
            run(
                1,
                2,
                {
                    a(1, 2)
                }
            )
        }
        """,
    )

    @Test
    fun `java lists that mix both styles get one per line`() = check(
        SourceLanguage.JAVA,
        """
        @Inject(method = "a(II)V", at = @At("HEAD"),
            cancellable = true)
        private void a(Map<String, List<Integer>> a, int b,
                       CallbackInfo ci) throws A, B {
            b(a, "x, y",
                (c, d) -> c);
            new A<B, C>(1, 2,
                3);
        }
        """,
        """
        @Inject(
            method = "a(II)V",
            at = @At("HEAD"),
            cancellable = true
        )
        private void a(
            Map<String, List<Integer>> a,
            int b,
            CallbackInfo ci
        ) throws A, B {
            b(
                a,
                "x, y",
                (c, d) -> c
            );
            new A<B, C>(
                1,
                2,
                3
            );
        }
        """,
    )

    @Test
    fun `lists in one style stay as they are`() {
        check(
            SourceLanguage.JAVA,
            """
            void a(int a, int b, int c) {
                b(
                    a, b, c
                );
                b(a,
                    b,
                    c);
                b(a, b, () -> {
                    c();
                });
                b(a(
                    1
                ), b, c);
                for (int i = 0, j = 1,
                    k = 2; i < j; i++, j--) {
                }
                String[] d = {"a", "b",
                    "c"};
                b(List.of(1, 2,
                    3, 4));
            }
            """,
        )
        check(
            SourceLanguage.KOTLIN,
            """
            fun `a, (b`(a: Int, b: Int, c: Int) = b(a, b, object : A(1) {
                val c = mutableListOf<Int>(
                    1, 2,
                    3, 4,
                )
            })
            """,
        )
    }

    @Test
    fun `lists with a line that a stonecutter comment applies to stay as they are`() {
        check(
            SourceLanguage.JAVA,
            """
            void a(
                //? if >= 1.21
                int a, int b,
                int c
            ) {
                b(a, /*? if >= 1.21 {*/ b, /*?}*/
                    c);
            }
            """,
        )
        check(
            SourceLanguage.KOTLIN,
            """
            draw(
                a, b,
                //? if >= 1.21 {
                c, d,
                //?} else {
                /*e, f,
                *///?}
                g,
            )
            """,
            """
            draw(
                a,
                b,
                //? if >= 1.21 {
                c,
                d,
                //?} else {
                /*e, f,
                *///?}
                g,
            )
            """,
        )
    }
}
