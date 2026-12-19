package org.polyfrost.gradle

import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.InclusiveRepositoryContentDescriptor
import org.gradle.api.artifacts.repositories.MavenArtifactRepository

object ModRepositories {
    fun configure(
        repositories: RepositoryHandler,
        lwjglFromCentral: Boolean = false,
        exclusive: Boolean = true,
    ) = with(repositories) {
        val local = mavenLocal { name = "MavenLocal" }
        val releases = maven(url = "https://repo.polyfrost.org/releases", name = "PolyfrostReleases")
        val snapshots = maven(url = "https://repo.polyfrost.org/snapshots", name = "PolyfrostSnapshots")
        scoped(exclusive, listOf(local, releases, snapshots)) { includeGroupAndSubgroups("org.polyfrost") }
        strict(exclusive, "https://maven.fabricmc.net/", "FabricMC") { includeGroupAndSubgroups("net.fabricmc") }
        strict(exclusive, "https://maven.ornithemc.net/releases", "OrnitheMC") { includeGroupAndSubgroups("net.ornithemc") }
        strict(exclusive, "https://thedarkcolour.github.io/KotlinForForge/", "KotlinForForge") { includeGroup("thedarkcolour") }
        strict(exclusive, "https://maven.neoforged.net/releases", "NeoForgedMixin") {
            includeGroup("org.spongepowered")
            includeGroup("de.oceanlabs.mcp")
        }
        strict(exclusive, "https://maven.kikugie.dev/snapshots", "KikuGieSnapshots") { includeGroup("dev.kikugie.fletching-table") }
        strict(exclusive, "https://maven.taumc.org/releases", "TauMC") { includeGroup("dev.rdh") }
        strict(exclusive, "https://maven.deftu.dev/releases", "Deftu") { includeGroupAndSubgroups("dev.deftu") }
        // Mod Menu's 1.8.9 port is published to OrnitheMC's maven under the Terraformers group
        val terraformers = listOf(
            maven(url = "https://maven.terraformersmc.com/", name = "TerraformersMC"),
            maven(url = "https://maven.ornithemc.net/releases", name = "OrnitheMCModMenu"),
        )
        scoped(exclusive, terraformers) { includeGroup("com.terraformersmc") }
        strict(exclusive, "https://maven.cloverclient.com/releases", "CloverClient") { includeGroup("pl.tomgirl") }
        strict(exclusive, "https://repo.hypixel.net/repository/Hypixel/", "Hypixel") { includeGroup("net.hypixel") }
        strict(exclusive, "https://maven.bawnorton.com/releases", "Bawnorton") { includeGroupAndSubgroups("com.github.bawnorton") }
        strict(exclusive, "https://maven.parchmentmc.org", "ParchmentMC") { includeGroup("org.parchmentmc.data") }
        strict(exclusive, "https://maven.gegy.dev/releases", "Gegy") { includeGroup("dev.lambdaurora") }
        strict(exclusive, "https://www.cursemaven.com", "CurseForge") { includeGroup("curse.maven") }
        strict(exclusive, "https://api.modrinth.com/maven", "Modrinth") { includeGroup("maven.modrinth") }
        scoped(exclusive, listOf(google())) { includeGroupAndSubgroups("androidx") }
        if (lwjglFromCentral) {
            scoped(exclusive, listOf(mavenCentral { name = "MavenCentralLWJGL" })) { includeGroup("org.lwjgl") }
        }
        maven(url = "https://central.sonatype.com/repository/maven-snapshots", name = "SonatypeSnapshots")
            .content { includeGroup("net.kyori") }
        maven(url = "https://redirector.kotlinlang.org/maven/compose-dev", name = "ComposeDev")
            .content { includeGroup("org.jetbrains.skiko") }
        mavenCentral()
    }

    private fun RepositoryHandler.maven(url: String, name: String): MavenArtifactRepository = maven {
        this.name = name
        setUrl(url)
    }

    private fun RepositoryHandler.strict(
        exclusive: Boolean,
        url: String,
        name: String,
        groups: InclusiveRepositoryContentDescriptor.() -> Unit,
    ) = scoped(exclusive, listOf(maven(url, name)), groups)

    private fun RepositoryHandler.scoped(
        exclusive: Boolean,
        repos: List<ArtifactRepository>,
        groups: InclusiveRepositoryContentDescriptor.() -> Unit,
    ) {
        if (!exclusive) {
            repos.forEach { repo -> repo.content { groups() } }
            return
        }
        exclusiveContent {
            forRepositories(*repos.toTypedArray())
            filter { groups() }
        }
    }
}
