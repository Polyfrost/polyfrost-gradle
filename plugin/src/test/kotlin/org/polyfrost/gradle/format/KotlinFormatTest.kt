package org.polyfrost.gradle.format

import com.diffplug.spotless.glue.ktlint.compat.KtLintCompat1Dot0Dot0Adapter
import java.nio.file.Files
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.format.ConditionEdges
import org.polyfrost.gradle.features.format.KtlintSettings
import org.polyfrost.gradle.features.format.OperatorBreaks
import org.polyfrost.gradle.features.format.StonecutterIndent
import org.polyfrost.gradle.features.quality.SourceLanguage

class KotlinFormatTest {
    private val ktlint = KtLintCompat1Dot0Dot0Adapter()
    private val file = Files.createTempFile("Format", ".kt").also { it.toFile().deleteOnExit() }

    private fun format(text: String): String {
        val protected = OperatorBreaks.protect(ConditionEdges.trim(text, SourceLanguage.KOTLIN))
        val formatted = OperatorBreaks.restore(ktlint.format(protected, file, null, KtlintSettings.overrides))
        return StonecutterIndent.align(ConditionEdges.trim(formatted, SourceLanguage.KOTLIN), SourceLanguage.KOTLIN)
    }

    @Test
    fun `stonecutter comments that split a function header keep the header indent on every branch`() {
        listOf(
            """
            object Blur {
                //? if > 1.8.9 {
                @JvmStatic
                fun draw(graphics: Graphics, alpha: Float = 1f) {
                //?} else {
                /*@JvmStatic
                fun draw(alpha: Float = 1f) {
                *///?}
                    val strength = alpha.coerceIn(0f, 1f)
                    //? if >= 1.21.8 {
                    extract(graphics, strength)
                    //?} else {
                    /*if (legacy) return
                    blur(strength)
                    *///?}
                }

                //? if >= 26.4 {
                override fun extractRenderState(ctx: Graphics) {
                //?} elif > 1.8.9 {
                /*//~ if >= 26.1 'render' -> 'extractRenderState'
                override fun extractRenderState(ctx: Graphics, mouseX: Int, mouseY: Int, tickDelta: Float) {
                *///?} else {
                /*override fun render(mouseX: Int, mouseY: Int, tickDelta: Float) {
                *///?}
                    if (closed) return
                }
            }
            """,
            """
            object Blur {
                //? if > 1.8.9 {
                /*@JvmStatic
                fun draw(graphics: Graphics, alpha: Float = 1f) {
                *///?} else {
                @JvmStatic
                fun draw(alpha: Float = 1f) {
                //?}
                    val strength = alpha.coerceIn(0f, 1f)
                    //? if >= 1.21.8 {
                    /*extract(graphics, strength)
                    *///?} else {
                    if (legacy) return
                    blur(strength)
                    //?}
                }

                //? if >= 26.4 {
                /*override fun extractRenderState(ctx: Graphics) {
                *///?} elif > 1.8.9 {
                /*//~ if >= 26.1 'render' -> 'extractRenderState'
                override fun extractRenderState(ctx: Graphics, mouseX: Int, mouseY: Int, tickDelta: Float) {
                *///?} else {
                override fun render(mouseX: Int, mouseY: Int, tickDelta: Float) {
                //?}
                    if (closed) return
                }
            }
            """,
        ).map { it.trimIndent() + "\n" }.forEach { assertEquals(it, format(it)) }
    }

    @Test
    fun `extra blank lines and blank lines at the edges of bodies are removed`() {
        val before = """
            package a


            class A {

                val a = 1


                fun b(): Int {

                    if (a == 1) {

                        return 2

                    }


                    return a

                }

            }
        """.trimIndent() + "\n"
        val after = """
            package a

            class A {
                val a = 1

                fun b(): Int {
                    if (a == 1) {
                        return 2
                    }

                    return a
                }
            }
        """.trimIndent() + "\n"
        assertEquals(after, format(before))
    }

    @Test
    fun `blank lines around annotated declarations are demanded, but not above comments or at the edges of a stonecutter condition`() {
        val before = """
            object A {
                val one = 1
                //? if >= 1.21.8 {
                /** Two. */
                val two = 2
                @JvmField
                val three = 3
                //?}
                val four = 4
                // half of nine
                val half = 4.5

                //? if < 1.21.8 {

                /*/** Five. */
                val five = 5

                *///?} else {

                val five = 6

                //?}

                //? if >= 26.4

                /** Six. */
                fun six() {
                    one
                }
                //? if >= 26.4 {

                /** Seven. */
                @JvmStatic
                fun seven() = 7
                //?}
            }
        """.trimIndent() + "\n"
        val after = """
            object A {
                val one = 1
                //? if >= 1.21.8 {
                /** Two. */
                val two = 2

                @JvmField
                val three = 3
                //?}
                val four = 4
                // half of nine
                val half = 4.5

                //? if < 1.21.8 {
                /*/** Five. */
                val five = 5
                *///?} else {
                val five = 6
                //?}

                //? if >= 26.4
                /** Six. */
                fun six() {
                    one
                }

                //? if >= 26.4 {
                /** Seven. */
                @JvmStatic
                fun seven() = 7
                //?}
            }
        """.trimIndent() + "\n"
        assertEquals(after, format(before))
        assertEquals(after, format(after))
    }

    @Test
    fun `disabled code whose first line alone sits too deep keeps the rest of its lines`() {
        val expected = """
            object A {
                //? if >= 26.3 {
                private val text = builder().build()
                //?} else {
                /*private val text = builder()
                    .withShader("core/text").build()
                private val gray = builder()
                    .withShader("core/gray").build()
                *///?}
            }
        """.trimIndent() + "\n"
        val shifted = expected.replace("    /*private", "        /*private")
        assertEquals(expected, format(shifted))
    }

    @Test
    fun `ktlint keeps the line a stonecutter comment applies to on one line`() {
        val source = """
            object A {
                private val pipeline by lazy {
                    //~ if >=26.4 'RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)' -> 'guiPipeline(RenderPipeline.builder(GUI_SNIPPET)'
                    guiPipeline(RenderPipeline.builder(GUI_SNIPPET)
                        .withLocation(location("particles"))
                        .build())
                }

                fun draw(graphics: Graphics,
                    //? if >=1.21.6
                    pipeline: RenderPipeline,
                    x: Int) {
                    //? if >=26.2
                    begin(); end()
                }

                //? if >1.8.9
                @JvmStatic @JvmOverloads fun reset(force: Boolean = false) = Unit
            }
        """.trimIndent() + "\n"
        assertEquals(source, format(source))
    }

    @Test
    fun `operators only move to another line when no stonecutter comment applies to it`() {
        val split = """
            class Hit(val attacker: Player) {
                val critical = attacker.fallDistance > 0f
                    //? if >1.8.9 {
                    && !attacker.onGround()
                    && !attacker.onClimbable()
                    //?} else {
                    /*&& !attacker.onGround
                    *///?}
                    && !attacker.isInWater()
                    && attacker.vehicle == null

                val near = attacker.isNear
                    && (
                        attacker.isAlive
                            //? if >=1.21
                            || attacker.isGhost
                            || attacker.isBot
                        )

                val name = attacker.name ?:
                    //? if >=1.21 {
                    "new"
                    //?} else {
                    /*"old"
                    *///?}
            }
        """.trimIndent() + "\n"
        val expected = split.replace("attacker.isNear\n        && (", "attacker.isNear &&\n        (")
        assertEquals(expected.lines().map(String::trim), format(split).lines().map(String::trim))
        assertEquals(expected, format(expected))
    }

    @Test
    fun `ktlint keeps class headers split by stonecutter comments on their lines`() {
        val source = """
            class Entrypoint
            //? if fabric {
                : ClientModInitializer
            //?}
            {
                private class Draw
                //? if >=1.21.10
                    : PooledGeometry
                {
                    var frame = 0
                }
            }
        """.trimIndent() + "\n"
        assertEquals(source.lines().map(String::trim), format(source).lines().map(String::trim))
    }

    @Test
    fun `commented out blocks after disabled code take the indent of the code after them`() {
        val source = """
            //? if >=26.3 {
            class Layer : Renderer() {
            //?} else {
            /*class Layer : LegacyRenderer() {
            *///?}

                //? if <26.1 {
                /*fun old() = Unit
                *///?}
                private fun tint() = Unit

                fun make(): Int {
                    val target =
                        //? if >=26.3 {
                        create(1)
                        //?} else {
                        /*create(2)
                        *///?}
                    //? if <1.21.5 {
                    /*target.filter()
                    *///?}
                    return target
                }
            }
        """.trimIndent() + "\n"
        assertEquals(source, format(source))
    }
}
