package org.polyfrost.gradle.format

import com.diffplug.spotless.glue.ktlint.compat.KtLintCompat1Dot0Dot0Adapter
import java.nio.file.Files
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.format.KtlintSettings
import org.polyfrost.gradle.features.format.StonecutterIndent
import org.polyfrost.gradle.features.quality.SourceLanguage

class KotlinFormatTest {
    private val ktlint = KtLintCompat1Dot0Dot0Adapter()
    private val file = Files.createTempFile("Format", ".kt").also { it.toFile().deleteOnExit() }

    private fun format(text: String): String =
        StonecutterIndent.align(ktlint.format(text, file, null, KtlintSettings.overrides), SourceLanguage.KOTLIN)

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
}
