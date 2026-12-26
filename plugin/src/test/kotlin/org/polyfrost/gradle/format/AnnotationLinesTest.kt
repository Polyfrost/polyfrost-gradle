package org.polyfrost.gradle.format

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.format.AnnotationLines

class AnnotationLinesTest {
    private fun check(before: String, after: String = before) {
        assertEquals(after.trimIndent(), AnnotationLines.split(before.trimIndent()))
        assertEquals(after.trimIndent(), AnnotationLines.split(after.trimIndent()))
    }

    @Test
    fun `every annotation of a declaration gets its own line`() = check(
        """
        @Serializable data class A(
            @JvmField val inConstructor: Int,
            @SerialName("b") private val b: @Composable () -> Unit = @Composable { },
        ) {
            @JvmStatic @JvmOverloads fun draw(@Suppress("x") a: Int = 1) = a
            @Volatile private var count = 0
            @get:JvmName("size") @set:[A B] internal var size = 0 // kept
            @Deprecated("use draw()", ReplaceWith("draw(\")\")")) override fun old() {
                @Suppress("UNCHECKED_CAST") val list = any as List<Int>
            }
            @Inject constructor() : this(1)
            @kotlin.jvm.JvmStatic fun interface B
        }
        """,
        """
        @Serializable
        data class A(
            @JvmField val inConstructor: Int,
            @SerialName("b") private val b: @Composable () -> Unit = @Composable { },
        ) {
            @JvmStatic
            @JvmOverloads
            fun draw(@Suppress("x") a: Int = 1) = a
            @Volatile
            private var count = 0
            @get:JvmName("size")
            @set:[A B]
            internal var size = 0 // kept
            @Deprecated("use draw()", ReplaceWith("draw(\")\")"))
            override fun old() {
                @Suppress("UNCHECKED_CAST")
                val list = any as List<Int>
            }
            @Inject
            constructor() : this(1)
            @kotlin.jvm.JvmStatic
            fun interface B
        }
        """,
    )

    @Test
    fun `annotations that share a line above the declaration are split, and arguments may span lines`() = check(
        """
        @JvmStatic @Deprecated(
            "gone",
        ) fun a() = 1
        @A @B

        fun b() = "@C fun c()"
        """,
        """
        @JvmStatic
        @Deprecated(
            "gone",
        )
        fun a() = 1
        @A
        @B

        fun b() = "@C fun c()"
        """,
    )

    @Test
    fun `annotations on anything but a declaration stay where they are`() = check(
        """
        @file:JvmName("A") @file:Suppress("x")

        package a

        val lambda = run(
            @Composable { },
            @Foo object : Runnable { },
        )
        val text = "${'$'}{list.map { "@A fun" }}"
        /** @see fun */
        fun a() {
            @Suppress("x") return b
            @Suppress("x") data = 1
            @Suppress("x") /* why */ val c = 1
        }

        val size: Int
            @JvmName("size") get() = 1
        """,
    )

    @Test
    fun `lines a stonecutter comment applies to are never split`() = check(
        """
        object A {
            //? if >= 1.21 {
            @JvmStatic fun a() = 1
            //?} else {
            /*@JvmStatic fun a() = 2
            *///?}

            //? if >= 1.21
            @JvmStatic fun b() = 1

            //~ if >= 26.1 'x' -> 'y'

            @JvmStatic fun x() = 1

            @JvmStatic fun c(/*? if >= 1.21 {*/ a: Int /*?}*/) = 1
        }
        """,
        """
        object A {
            //? if >= 1.21 {
            @JvmStatic
            fun a() = 1
            //?} else {
            /*@JvmStatic fun a() = 2
            *///?}

            //? if >= 1.21
            @JvmStatic fun b() = 1

            //~ if >= 26.1 'x' -> 'y'

            @JvmStatic fun x() = 1

            @JvmStatic fun c(/*? if >= 1.21 {*/ a: Int /*?}*/) = 1
        }
        """,
    )
}
