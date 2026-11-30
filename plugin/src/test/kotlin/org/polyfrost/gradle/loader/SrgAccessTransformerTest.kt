package org.polyfrost.gradle.loader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.loader.MixinRefmaps
import org.polyfrost.gradle.features.loader.SrgAccessTransformers
import org.polyfrost.gradle.features.loader.SrgNames

class SrgAccessTransformerTest {
    private val mojang = """
        # {"fileName":"client.txt"}
        net.minecraft.client.Minecraft -> enn:
            int fps -> aB
            net.minecraft.client.Options options -> m
            12:13:net.minecraft.client.Minecraft getInstance() -> N
            void setScreen(net.minecraft.client.gui.screens.Screen) -> a
            int[] counts(int,java.lang.String[]) -> b
        net.minecraft.client.Options -> enr:
        net.minecraft.client.gui.screens.Screen -> eyk:
    """.trimIndent()

    private val tsrg = "tsrg2 obf srg id\n" +
        "enn net/minecraft/client/Minecraft\n" +
        "\taB f_90977_ 90977\n" +
        "\tm f_91066_ 91066\n" +
        "\tN ()Lenn; m_91087_ 91087\n" +
        "\t\tstatic\n" +
        "\ta (Leyk;)V m_91152_ 91152\n" +
        "\t\t0 o p_91153_ 91153\n" +
        "\tb (I[Ljava/lang/String;)[I m_1_ 1\n" +
        "enr net/minecraft/client/Options\n"

    private val names = SrgNames.compose(mojang, tsrg)

    @Test
    fun `fields and methods resolve through the obfuscated names`() {
        assertEquals("f_90977_", names.field("net/minecraft/client/Minecraft", "fps"))
        assertEquals("m_91087_", names.method("net/minecraft/client/Minecraft", "getInstance", "()Lnet/minecraft/client/Minecraft;"))
        assertEquals("m_91152_", names.method("net/minecraft/client/Minecraft", "setScreen", "(Lnet/minecraft/client/gui/screens/Screen;)V"))
        assertEquals("m_1_", names.method("net/minecraft/client/Minecraft", "counts", "(I[Ljava/lang/String;)[I"))
        assertNull(names.field("net/minecraft/client/Minecraft", "missing"))
    }

    @Test
    fun `access transformer members become srg names and classes stay`() {
        val named = "public net.minecraft.client.Minecraft\npublic net.minecraft.client.Minecraft fps\n" +
            "public-f net.minecraft.client.Minecraft options\npublic net.minecraft.client.Minecraft setScreen(Lnet/minecraft/client/gui/screens/Screen;)V\n"
        val result = SrgAccessTransformers.remap(named, names)
        assertEquals(emptyList<String>(), result.missing)
        assertEquals(
            "public net.minecraft.client.Minecraft\npublic net.minecraft.client.Minecraft f_90977_\n" +
                "public-f net.minecraft.client.Minecraft f_91066_\npublic net.minecraft.client.Minecraft m_91152_(Lnet/minecraft/client/gui/screens/Screen;)V\n",
            result.text,
        )
    }

    @Test
    fun `unknown members are reported`() {
        val result = SrgAccessTransformers.remap("public net.minecraft.client.Minecraft nope\n", names)
        assertEquals(listOf("public net.minecraft.client.Minecraft nope"), result.missing)
    }

    @Test
    fun `mixin configs get the refmap once`() {
        val updated = MixinRefmaps.withRefmap("{\"package\": \"a.mixin\", \"client\": [\"M\"]}", "fixture.refmap.json")!!
        assertTrue("\"refmap\": \"fixture.refmap.json\"" in updated, updated)
        assertNull(MixinRefmaps.withRefmap(updated, "fixture.refmap.json"))
        assertNull(MixinRefmaps.withRefmap("not json", "fixture.refmap.json"))
    }
}
