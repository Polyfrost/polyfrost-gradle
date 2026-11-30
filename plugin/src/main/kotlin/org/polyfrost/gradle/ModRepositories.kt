package org.polyfrost.gradle

import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.InclusiveRepositoryContentDescriptor
import org.gradle.api.artifacts.repositories.MavenArtifactRepository

object ModRepositories {
    const val MAVEN_CENTRAL = "https://maven-central.storage-download.googleapis.com/maven2/"

    fun configure(repositories: RepositoryHandler) = with(repositories) {
        val local = mavenLocal { name = "MavenLocal" }
        val releases = maven(url = "https://repo.polyfrost.org/releases", name = "PolyfrostReleases")
        val snapshots = maven(url = "https://repo.polyfrost.org/snapshots", name = "PolyfrostSnapshots")
        exclusiveContent {
            forRepositories(local, releases, snapshots)
            filter { includeGroupAndSubgroups("org.polyfrost") }
        }
        strict("https://maven.fabricmc.net/", "FabricMC") { includeGroupAndSubgroups("net.fabricmc") }
        strict("https://maven.ornithemc.net/releases", "OrnitheMC") { includeGroupAndSubgroups("net.ornithemc") }
        strict("https://thedarkcolour.github.io/KotlinForForge/", "KotlinForForge") { includeGroup("thedarkcolour") }
        strict("https://maven.neoforged.net/releases", "NeoForgedMixin") {
            includeGroup("org.spongepowered")
            includeGroup("de.oceanlabs.mcp")
        }
        strict("https://maven.taumc.org/releases", "TauMC") { includeGroup("dev.rdh") }
        strict("https://maven.deftu.dev/releases", "Deftu") { includeGroupAndSubgroups("dev.deftu") }
        strict("https://maven.terraformersmc.com/", "TerraformersMC") { includeGroup("com.terraformersmc") }
        strict("https://maven.cloverclient.com/releases", "CloverClient") { includeGroup("pl.tomgirl") }
        strict("https://repo.hypixel.net/repository/Hypixel/", "Hypixel") { includeGroup("net.hypixel") }
        strict("https://maven.bawnorton.com/releases", "Bawnorton") { includeGroupAndSubgroups("com.github.bawnorton") }
        strict("https://maven.parchmentmc.org", "ParchmentMC") { includeGroup("org.parchmentmc.data") }
        strict("https://maven.gegy.dev/releases", "Gegy") { includeGroup("dev.lambdaurora") }
        strict("https://www.cursemaven.com", "CurseForge") { includeGroup("curse.maven") }
        strict("https://api.modrinth.com/maven", "Modrinth") { includeGroup("maven.modrinth") }
        exclusiveContent {
            forRepository { google() }
            filter { includeGroupAndSubgroups("androidx") }
        }
        maven(url = "https://central.sonatype.com/repository/maven-snapshots", name = "SonatypeSnapshots")
            .content { includeGroup("net.kyori") }
        maven(url = "https://redirector.kotlinlang.org/maven/compose-dev", name = "ComposeDev")
            .content { includeGroup("org.jetbrains.skiko") }
        maven(url = MAVEN_CENTRAL, name = "MavenCentral")
    }

    private fun RepositoryHandler.maven(url: String, name: String): MavenArtifactRepository = maven {
        this.name = name
        setUrl(url)
    }

    private fun RepositoryHandler.strict(url: String, name: String, groups: InclusiveRepositoryContentDescriptor.() -> Unit) =
        exclusiveContent {
            forRepository { maven(url, name) }
            filter { groups() }
        }
}
