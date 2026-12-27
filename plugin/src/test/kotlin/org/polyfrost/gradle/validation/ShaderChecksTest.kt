package org.polyfrost.gradle.validation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.validation.ShaderChecks

class ShaderChecksTest {
    @Test
    fun `shaders start with their version`() {
        assertEquals(0, ShaderChecks.version("a.fsh", "#version 330\nvoid main() {}").size)
        for (text in listOf("", "\n#version 330", "//? if >1.8.9 {\n#version 330", "\uFEFF#version 330")) {
            assertEquals(1, ShaderChecks.version("a.fsh", text).size, text)
        }
    }

    @Test
    fun `includes and other files are not shaders`() {
        assertTrue(ShaderChecks.isShader("assets/mod/shaders/core/a.fsh"))
        assertFalse(ShaderChecks.isShader("assets/mod/shaders/include/a.glsl"))
        assertFalse(ShaderChecks.isShader("assets/mod/shaders/post/a.json"))
    }

    @Test
    fun `inputs and outputs need a location`() {
        val source = """
            #version 330
            #define OUT out vec4 macro;
            uniform sampler2D Sampler0;
            layout(std140) uniform Info { vec2 size; };
            layout(location = 0) in vec2 uv;
            in vec2 bare;
            // out vec4 comment;
            #ifndef OIT_ALPHA_ONLY
            flat out vec4 fragColor;
            #endif
            layout(location = 1) flat out int index;
            layout(origin_upper_left) in vec4 gl_FragCoord;
            void helper(in vec2 a, out vec4 b);
            void main() {
                fragColor = vec4(1);
            }
            out
                vec4 last;
        """.trimIndent()
        assertEquals(
            listOf("6 in bare has no location.", "9 out fragColor has no location.", "17 out last has no location."),
            ShaderChecks.locations("a.fsh", source).map { "${it.line} ${it.message}" },
        )
    }

    @Test
    fun `only shaders that this version uses count`() {
        val names = listOf("core/glass", "mod:post/blur", "shaders/core/raw.fsh").map(ShaderChecks::baseName).toSet()
        assertTrue(ShaderChecks.isUsed("assets/mod/shaders/core/glass.fsh", names))
        assertTrue(ShaderChecks.isUsed("assets/mod/shaders/post/blur.vsh", names))
        assertTrue(ShaderChecks.isUsed("assets/mod/shaders/core/raw.fsh", names))
        assertTrue(ShaderChecks.isUsed("assets/minecraft/shaders/core/entity.fsh", names))
        assertFalse(ShaderChecks.isUsed("assets/mod/shaders/core/glass_legacy.fsh", names))
        assertFalse(ShaderChecks.isUsed("assets/minecraft/shaders/program/old.fsh", names))
    }
}
