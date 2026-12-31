package org.polyfrost.gradle.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.format.MemberSpacing

class MemberSpacingTest {
    private fun check(input: String, expected: String = input) {
        assertEquals(expected.trimIndent(), MemberSpacing.separate(input.trimIndent()))
        assertEquals(expected.trimIndent(), MemberSpacing.separate(expected.trimIndent()))
    }

    @Test
    fun `annotated members get a blank line before them`() = check(
        """
        abstract class M {
            @Shadow
            private boolean detached;
            @Shadow
            @Final
            private Vector3f up;
            private int plain;
            private int other;
            // why
            @Unique
            private int commented = new int[]{1}.length;
            @Shadow
            abstract void a();
            void b() {
            }
            @Inject(method = {"a;", "b"}, at = @At("HEAD"))
            private void c() {
            }
        }
        """,
        """
        abstract class M {
            @Shadow
            private boolean detached;

            @Shadow
            @Final
            private Vector3f up;
            private int plain;
            private int other;

            // why
            @Unique
            private int commented = new int[]{1}.length;

            @Shadow
            abstract void a();
            void b() {
            }

            @Inject(method = {"a;", "b"}, at = @At("HEAD"))
            private void c() {
            }
        }
        """,
    )

    @Test
    fun `the blank line stays outside of stonecutter conditions`() = check(
        """
        class M {
            int a;
            //? if >1.8.9 {
            @Shadow
            int b;
            //?} else {
            /*@Shadow
            int c;
            *///?}
            @Shadow
            int d;
            //? if 1.8.9 {
            int e;
            //?}
            @Shadow
            int f;
            //? if 1.8.9
            @Shadow
            int g;
        }
        """,
        """
        class M {
            int a;

            //? if >1.8.9 {
            @Shadow
            int b;
            //?} else {
            /*@Shadow
            int c;
            *///?}

            @Shadow
            int d;
            //? if 1.8.9 {
            int e;
            //?}

            @Shadow
            int f;

            //? if 1.8.9
            @Shadow
            int g;
        }
        """,
    )

    @Test
    fun `only class members count`() = check(
        """
        import a.B;
        @interface Marker {
        }
        enum E {
            @Deprecated
            A,
            @Deprecated
            B;
            int x;
            private @Nullable String y;
            @interface Inner {
            }
            void m() {
                int a = 1;
                @SuppressWarnings("unused")
                int b = 2;
                if (a > 0) {
                    a++;
                }
                @SuppressWarnings("unused")
                int c = 3;
            }
        }
        """,
    )

    @Test
    fun `anonymous classes and records have members too`() = check(
        """
        record R(int a) {
            static int x;
            @Override
            public String toString() {
                return new Object() {
                    int y;
                    @Override
                    public String toString() {
                        return "";
                    }
                }.toString();
            }
        }
        """,
        """
        record R(int a) {
            static int x;

            @Override
            public String toString() {
                return new Object() {
                    int y;

                    @Override
                    public String toString() {
                        return "";
                    }
                }.toString();
            }
        }
        """,
    )
}
