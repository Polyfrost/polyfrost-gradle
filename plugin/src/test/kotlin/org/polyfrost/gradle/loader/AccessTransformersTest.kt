package org.polyfrost.gradle.loader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.loader.AccessTransformers

class AccessTransformersTest {
    @Test
    fun `each class tweaker entry becomes the matching access transformer line`() {
        val tweaker = """
            classTweaker v1 official

            accessible class net/minecraft/client/gui/Gui${'$'}HeartType
            accessible field net/minecraft/client/Minecraft fps I
            mutable field net/minecraft/client/Options gamma Lnet/minecraft/client/OptionInstance;
            accessible method net/minecraft/client/Minecraft isMultiplayerServer ()Z
            extendable method net/minecraft/client/gui/screens/Screen init ()V
            transitive-accessible class net/minecraft/client/KeyMapping
        """.trimIndent()

        assertEquals(
            listOf(
                "public net.minecraft.client.gui.Gui\$HeartType",
                "public net.minecraft.client.Minecraft fps",
                "public-f net.minecraft.client.Options gamma",
                "public net.minecraft.client.Minecraft isMultiplayerServer()Z",
                "public-f net.minecraft.client.gui.screens.Screen init()V",
                "public net.minecraft.client.KeyMapping",
            ),
            AccessTransformers.fromClassTweaker(tweaker).trimEnd().lines(),
        )
    }

    @Test
    fun `stonecutter-disabled lines and the header produce nothing`() {
        val tweaker = "classTweaker v1 official\n\n#? if < 26.2\n#accessible method net/minecraft/client/Minecraft isMultiplayerServer ()Z\n"
        assertEquals("", AccessTransformers.fromClassTweaker(tweaker))
    }

    @Test
    fun `interface injection has no access transformer form and is reported`() {
        val line = "transitive-inject-interface net/minecraft/client/Minecraft org/polyfrost/oneconfig/internal/legacy/compat/MinecraftCompat"
        assertNull(AccessTransformers.convert(line))
        assertEquals(listOf(line), AccessTransformers.unsupported("classTweaker v1 named\n$line\n"))
    }
}
