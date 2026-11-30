package org.polyfrost.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.features.ForgePackages

class ForgePackagesTest {
    @Test
    fun `forge names map back to the neoforge name the rewrite would produce them from`() {
        assertEquals("net.neoforged.neoforge.common.NeoForge", ForgePackages.toNeoForge("net.minecraftforge.common.MinecraftForge"))
        assertEquals("net.neoforged.fml.common.Mod", ForgePackages.toNeoForge("net.minecraftforge.fml.common.Mod"))
        assertEquals("net.neoforged.bus.api.SubscribeEvent", ForgePackages.toNeoForge("net.minecraftforge.eventbus.api.SubscribeEvent"))
        assertEquals("net.neoforged.neoforge.client.event.ClientTickEvent", ForgePackages.toNeoForge("net.minecraftforge.client.event.ClientTickEvent"))
        assertEquals("NeoForge.EVENT_BUS", ForgePackages.toNeoForge("MinecraftForge.EVENT_BUS"))
    }

    @Test
    fun `every forward rewrite round trips`() {
        ForgePackages.replacements.forEach { (neo, forge) -> assertEquals(neo, ForgePackages.toNeoForge(forge)) }
    }

    @Test
    fun `find reports each forge name with its line`() {
        val text = "package a;\nimport net.minecraftforge.fml.common.Mod;\n//? if forge {\n/^net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(this);^/\n//?}\nimport net.neoforged.fml.ModList;\nMinecraftForge.EVENT_BUS.post(e);\nNeoForge.EVENT_BUS.post(e);\n"
        assertEquals(
            listOf(
                ForgePackages.Finding(2, "net.minecraftforge.fml.common.Mod"),
                ForgePackages.Finding(4, "net.minecraftforge.common.MinecraftForge.EVENT_BUS.register"),
                ForgePackages.Finding(7, "MinecraftForge.EVENT_BUS"),
            ),
            ForgePackages.find(text),
        )
    }
}
