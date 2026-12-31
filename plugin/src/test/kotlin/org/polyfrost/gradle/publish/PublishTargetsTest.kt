package org.polyfrost.gradle.publish

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.features.publish.PublishDependencies
import org.polyfrost.gradle.features.publish.PublishTargets

class PublishTargetsTest {
    private val tokens = mapOf("polyfrost.modrinth.token" to "mr", "polyfrost.curseforge.token" to "cf", "polyfrost.github.token" to "gh")

    private var cliCalls = 0

    private fun resolve(toml: Map<String, String>, gradle: Map<String, String> = tokens, force: Boolean = false, cli: String? = null) =
        PublishTargets.resolve(toml::get, gradle::get, force, githubCli = { cli.also { cliCalls++ } })

    @Test
    fun `ids and tokens present means a real publish`() {
        val targets = resolve(mapOf("publish.modrinth" to "abc", "publish.curseforge" to "123"))
        assertFalse(targets.dryRun, targets.reasons.joinToString())
        assertEquals("abc", targets.modrinth.projectId)
        assertEquals("mr", targets.modrinth.token)
        assertEquals("123", targets.curseforge.projectId)
        assertEquals("cf", targets.curseforge.token)
    }

    @Test
    fun `legacy id suffixed keys are accepted`() {
        val targets = resolve(mapOf("publish.modrinth.id" to "abc", "publish.curseforge.id" to "123"))
        assertFalse(targets.dryRun)
        assertEquals("abc", targets.modrinth.projectId)
        assertEquals("123", targets.curseforge.projectId)
    }

    @Test
    fun `a missing id makes a dry run that still lists the platform`() {
        val targets = resolve(mapOf("publish.curseforge" to "123"))
        assertTrue(targets.dryRun)
        assertTrue(targets.modrinth.enabled)
        assertNull(targets.modrinth.projectId)
        assertTrue(targets.reasons.any { it.contains("publish.modrinth") }, targets.reasons.joinToString())
    }

    @Test
    fun `only a build without any token is a dry run`() {
        val toml = mapOf("publish.modrinth" to "abc", "publish.curseforge" to "123")
        val partial = resolve(toml, mapOf("polyfrost.modrinth.token" to "mr"))
        assertFalse(partial.dryRun, partial.reasons.joinToString())
        assertNull(partial.curseforge.token)

        val none = resolve(toml, emptyMap())
        assertTrue(none.dryRun)
        assertTrue(none.reasons.any { it.contains("polyfrost.curseforge.token") }, none.reasons.joinToString())
    }

    @Test
    fun `an empty id disables that platform without a dry run`() {
        val targets = resolve(mapOf("publish.modrinth" to "abc", "publish.curseforge" to ""))
        assertFalse(targets.dryRun, targets.reasons.joinToString())
        assertFalse(targets.curseforge.enabled)
        assertTrue(targets.modrinth.enabled)
    }

    @Test
    fun `the token for a disabled platform is not needed`() {
        val targets = resolve(mapOf("publish.modrinth" to "abc", "publish.curseforge" to ""), mapOf("polyfrost.modrinth.token" to "mr"))
        assertFalse(targets.dryRun, targets.reasons.joinToString())
    }

    @Test
    fun `github releases are off until the repository is set`() {
        val toml = mapOf("publish.modrinth" to "abc", "publish.curseforge" to "123")
        val off = resolve(toml, tokens - "polyfrost.github.token")
        assertFalse(off.github.enabled)
        assertFalse(off.dryRun, off.reasons.joinToString())

        val on = resolve(toml + ("publish.github" to "Polyfrost/Example"))
        assertEquals("Polyfrost/Example", on.github.projectId)
        assertFalse(on.dryRun, on.reasons.joinToString())
    }

    @Test
    fun `the gh login stands in for a missing github token`() {
        val toml = mapOf("publish.modrinth" to "abc", "publish.curseforge" to "", "publish.github" to "Polyfrost/Example")
        val withoutToken = tokens - "polyfrost.github.token"
        assertEquals("cli", resolve(toml, withoutToken, cli = "cli").github.token)
        assertNull(resolve(toml, withoutToken).github.token)
        val githubOnly = resolve(toml + ("publish.modrinth" to ""), emptyMap(), cli = "cli")
        assertFalse(githubOnly.dryRun, githubOnly.reasons.joinToString())
        assertEquals(3, cliCalls)

        assertEquals("gh", resolve(toml, cli = "cli").github.token)
        assertNull(resolve(toml - "publish.github", withoutToken, cli = "cli").github.token)
        assertTrue(resolve(toml, withoutToken, force = true, cli = "cli").dryRun)
        assertEquals(3, cliCalls)
    }

    @Test
    fun `the gh login alone never makes a build without tokens live`() {
        val toml = mapOf("publish.modrinth" to "abc", "publish.curseforge" to "", "publish.github" to "Polyfrost/Example")
        assertTrue(resolve(toml, emptyMap(), cli = "cli").dryRun)
        assertEquals(0, cliCalls)
    }

    @Test
    fun `the dry run flag forces a dry run`() {
        val targets = resolve(mapOf("publish.modrinth" to "abc", "publish.curseforge" to "123"), force = true)
        assertTrue(targets.dryRun)
        assertTrue(targets.reasons.any { it.contains("polyfrost.publish.dryRun") }, targets.reasons.joinToString())
    }

    @Test
    fun `fabric nodes require oneconfig and fabric-api before the dsl slugs`() {
        val slugs = PublishDependencies.slugs(
            loader = ModLoader.FABRIC,
            oneconfig = true,
            fabricApi = true,
            osl = false,
            composeBundle = null,
            requires = listOf("fabric-language-kotlin"),
            optional = listOf("modmenu"),
        )
        assertEquals(listOf("oneconfig", "fabric-api", "fabric-language-kotlin"), slugs.requires)
        assertEquals(listOf("modmenu"), slugs.optional)
    }

    @Test
    fun `ornithe nodes never require fabric-api and require osl only when the mod uses it`() {
        val slugs = PublishDependencies.slugs(
            loader = ModLoader.ORNITHE,
            oneconfig = true,
            fabricApi = true,
            osl = true,
            composeBundle = null,
            requires = listOf("fabric-language-kotlin"),
            optional = emptyList(),
        )
        assertEquals(listOf("oneconfig", "osl", "fabric-language-kotlin"), slugs.requires)

        val withoutOsl = PublishDependencies.slugs(ModLoader.ORNITHE, oneconfig = false, fabricApi = true, osl = false, composeBundle = null, requires = emptyList(), optional = emptyList())
        assertEquals(emptyList<String>(), withoutOsl.requires)
    }

    @Test
    fun `kotlin mods on fabric and ornithe require fabric language kotlin`() {
        for (loader in listOf(ModLoader.FABRIC, ModLoader.ORNITHE)) {
            val slugs = PublishDependencies.slugs(loader, oneconfig = false, fabricApi = false, osl = loader == ModLoader.ORNITHE, composeBundle = null, requires = emptyList(), optional = emptyList(), kotlin = true)
            assertEquals(listOf("osl", "fabric-language-kotlin").filter { loader == ModLoader.ORNITHE || it != "osl" }, slugs.requires)
        }
        val curseforge = PublishDependencies.slugs(ModLoader.FABRIC, oneconfig = true, fabricApi = true, osl = false, composeBundle = null, requires = emptyList(), optional = emptyList(), kotlin = true)
        assertEquals(listOf("oneconfig", "fabric-api", "fabric-language-kotlin"), curseforge.requires)
    }

    @Test
    fun `fabric-api can be turned off and oneconfig is only added when used`() {
        val slugs = PublishDependencies.slugs(
            loader = ModLoader.FABRIC,
            oneconfig = false,
            fabricApi = false,
            osl = false,
            composeBundle = null,
            requires = emptyList(),
            optional = emptyList(),
        )
        assertEquals(emptyList<String>(), slugs.requires)
    }

    @Test
    fun `the compose bundle is required last and duplicates collapse`() {
        val slugs = PublishDependencies.slugs(
            loader = ModLoader.FABRIC,
            oneconfig = true,
            fabricApi = true,
            osl = false,
            composeBundle = "compose-multiplatform",
            requires = listOf("fabric-language-kotlin", "oneconfig"),
            optional = listOf("fabric-language-kotlin", "modmenu"),
        )
        assertEquals(listOf("oneconfig", "fabric-api", "fabric-language-kotlin", "compose-multiplatform"), slugs.requires)
        assertEquals(listOf("modmenu"), slugs.optional)
    }

    @Test
    fun `forge-like nodes require kotlin for forge and drop fabric-only slugs`() {
        val slugs = PublishDependencies.slugs(
            loader = ModLoader.NEOFORGE,
            oneconfig = true,
            fabricApi = true,
            osl = false,
            composeBundle = null,
            requires = listOf("fabric-language-kotlin", "polycompose"),
            optional = listOf("modmenu", "controlify"),
            kotlin = true,
        )
        assertEquals(listOf("oneconfig", "kotlin-for-forge", "polycompose"), slugs.requires)
        assertEquals(listOf("controlify"), slugs.optional)
    }

    @Test
    fun `a java mod on forge needs no kotlin for forge`() {
        val slugs = PublishDependencies.slugs(
            loader = ModLoader.FORGE,
            oneconfig = false,
            fabricApi = true,
            osl = false,
            composeBundle = null,
            requires = emptyList(),
            optional = emptyList(),
        )
        assertEquals(emptyList<String>(), slugs.requires)
    }
}
