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
            block: (Int, Int) -> Unit,
        ) {
            draw(
                "a, (b",
                x, // the x
                y,
                listOf(1, 2),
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
                },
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
    fun `values of arrays, collections, annotations, and enums get one per line`() {
        check(
            SourceLanguage.JAVA,
            """
            @Mixin(targets = {"a", "b",
                "c"})
            enum A implements B, C {
                D(1), E(2),
                F(3); // last
                int[][] g = {{1, 2}, {3, 4},
                    new int[] {5, 6,
                        7}};
                int h, i,
                    j;
            }
            """,
            """
            @Mixin(targets = {
                "a",
                "b",
                "c",
            })
            enum A implements B, C {
                D(1),
                E(2),
                F(3); // last
                int[][] g = {
                    {1, 2},
                    {3, 4},
                    new int[] {
                        5,
                        6,
                        7,
                    },
                };
                int h, i,
                    j;
            }
            """,
        )
        check(
            SourceLanguage.KOTLIN,
            """
            enum class A(val b: Int, val c: () -> Int = { 1 }) { D(1), E(2) }
            @B(c = ["a", "b",
                "c"])
            enum class F(val b: Int) : G { H(1), I(2),
                J(3) }
            val k = floatArrayOf(0f, 0f, 0f,
                1f, 1f, 1f)
            val l = m[1, 2,
                3]
            """,
            """
            enum class A(val b: Int, val c: () -> Int = { 1 }) { D(1), E(2) }
            @B(c = [
                "a",
                "b",
                "c",
            ])
            enum class F(val b: Int) : G {
                H(1),
                I(2),
                J(3),
            }
            val k = floatArrayOf(
                0f,
                0f,
                0f,
                1f,
                1f,
                1f,
            )
            val l = m[
                1,
                2,
                3,
            ]
            """,
        )
    }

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
                String[] d = {"a", "b", "c"};
                b(List.of(
                    1,
                    2
                ));
                new A() {{
                    b(1, 2);
                    int e, f,
                        g;
                }};
            }
            """,
        )
        check(
            SourceLanguage.KOTLIN,
            """
            fun `a, (b`(a: Int, b: Int, c: Int) = b(a, b, object : A(1) {
                val c = mutableListOf<Int>(
                    1, 2, 3, 4,
                )
            }) { d, e ->
                when (d) {
                    1, 2,
                    3 -> e
                }
            }
            """,
        )
    }

    @Test
    fun `lists that end on a line of their own get a trailing comma where one is allowed`() {
        check(
            SourceLanguage.KOTLIN,
            """
            @Suppress(
                "a" // why
            )
            class A<T>(
                val b: Int, val c: Int
            ) : B<T>(
                b
            ) {
                enum class D {
                    E,
                    F
                }
                enum class G {
                    H,
                    I;
                    fun j() = 1
                }
                enum class S {
                    T,
                    U; // last
                }
                enum class V {
                    W,
                    ;
                }
                val (
                    k,
                    l
                ) = m(b,
                    c)
                val n = (
                    k + l
                )
                val o = if (
                    k is Map<*, *> &&
                    l(
                        k
                    )
                ) { 1 } else when (
                    k
                ) { else -> 2 }
                val p = k to (
                    l
                )
                val q: (
                    Int
                ) -> Unit = r(
                )
            }
            """,
            """
            @Suppress(
                "a", // why
            )
            class A<T>(
                val b: Int, val c: Int,
            ) : B<T>(
                b,
            ) {
                enum class D {
                    E,
                    F,
                }
                enum class G {
                    H,
                    I;
                    fun j() = 1
                }
                enum class S {
                    T,
                    U, // last
                }
                enum class V {
                    W,
                    ;
                }
                val (
                    k,
                    l,
                ) = m(b,
                    c)
                val n = (
                    k + l
                )
                val o = if (
                    k is Map<*, *> &&
                    l(
                        k,
                    )
                ) { 1 } else when (
                    k
                ) { else -> 2 }
                val p = k to (
                    l
                )
                val q: (
                    Int
                ) -> Unit = r(
                )
            }
            """,
        )
        check(
            SourceLanguage.JAVA,
            """
            enum A {
                B,
                C
            }
            enum D {
                E,
                F;
                String[] g = {
                    "g"
                };
                void h(
                    int i
                ) {
                    {
                        if (i == 1) {
                            h(
                                1
                            );
                        }
                    }
                }
            }
            """,
            """
            enum A {
                B,
                C,
            }
            enum D {
                E,
                F;
                String[] g = {
                    "g",
                };
                void h(
                    int i
                ) {
                    {
                        if (i == 1) {
                            h(
                                1
                            );
                        }
                    }
                }
            }
            """,
        )
    }

    @Test
    fun `a stonecutter condition after the last item keeps the trailing comma away`() = check(
        SourceLanguage.KOTLIN,
        """
        draw(
            a
            //? if >= 1.21
            /*, b*/
        )
        draw(
            //? if >= 1.21
            a
        )
        draw(
            //? if >= 1.21 {
            a
            //?} else {
            /*b
            *///?}
        )
        """,
        """
        draw(
            a
            //? if >= 1.21
            /*, b*/
        )
        draw(
            //? if >= 1.21
            a,
        )
        draw(
            //? if >= 1.21 {
            a,
            //?} else {
            /*b
            *///?}
        )
        """,
    )

    @Test
    fun `an enum without a body doesn't turn the next class into a list`() = check(
        SourceLanguage.KOTLIN,
        """
        enum class A(val b: Int)

        class C(val d: Int) : E(d), F {
            val g = 1
        }
        """,
    )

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
