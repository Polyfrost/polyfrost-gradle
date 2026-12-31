package org.polyfrost.gradle

import org.gradle.api.artifacts.dsl.RepositoryHandler
import org.gradle.api.artifacts.repositories.ArtifactRepository
import org.gradle.api.artifacts.repositories.InclusiveRepositoryContentDescriptor
import org.gradle.api.artifacts.repositories.MavenArtifactRepository

object ModRepositories {
    private val LOOM_DUPLICATES = setOf("Fabric", "MavenRepo2", "Ornithe")

    private val MOJANG_ONLY = listOf("com.mojang", "com.paulscode", "org.lwjgl.lwjgl", "oshi-project", "tv.twitch")

    fun configure(
        repositories: RepositoryHandler,
        lwjglFromCentral: Boolean = false,
        exclusive: Boolean = true,
        local: Boolean = true,
    ) = with(repositories) {
        val own = mutableListOf<MavenArtifactRepository>()
        if (local) own += mavenLocal { name = "MavenLocal" }
        val releases = maven(url = "https://repo.polyfrost.org/releases", name = "PolyfrostReleases")
        releases.mavenContent { releasesOnly() }
        val snapshots = maven(url = "https://repo.polyfrost.org/snapshots", name = "PolyfrostSnapshots")
        own += listOf(releases, snapshots)
        scoped(exclusive, own) { includeGroupAndSubgroups("org.polyfrost") }
        strict(exclusive, "https://maven.fabricmc.net/", "FabricMC") { includeGroupAndSubgroups("net.fabricmc") }
        strict(exclusive, "https://maven.ornithemc.net/releases", "OrnitheMC") { includeGroupAndSubgroups("net.ornithemc") }
        strict(exclusive, "https://thedarkcolour.github.io/KotlinForForge/", "KotlinForForge") { includeGroup("thedarkcolour") }
        strict(exclusive, "https://maven.neoforged.net/releases", "NeoForgedMixin") {
            includeGroup("org.spongepowered")
            includeGroup("de.oceanlabs.mcp")
        }
        strict(exclusive, "https://maven.kikugie.dev/snapshots", "KikuGieSnapshots") { includeGroup("dev.kikugie.fletching-table") }
        // the Polyfrost Maven has copies of the versions our mods use, because the original servers can be down for hours
        val argentum = listOf(
            maven(url = "https://repo.polyfrost.org/releases", name = "PolyfrostTauMCMirror"),
            maven(url = "https://maven.taumc.org/releases", name = "TauMC"),
        )
        scoped(exclusive, argentum) {
            includeGroup("dev.rdh")
            includeGroup("org.embeddedt.celeritas")
        }
        strict(exclusive, "https://maven.deftu.dev/releases", "Deftu") { includeGroupAndSubgroups("dev.deftu") }
        // Mod Menu's 1.8.9 port is published to OrnitheMC's maven under the Terraformers group
        val terraformers = listOf(
            maven(url = "https://maven.terraformersmc.com/", name = "TerraformersMC"),
            maven(url = "https://maven.ornithemc.net/releases", name = "OrnitheMCModMenu"),
        )
        scoped(exclusive, terraformers) { includeGroup("com.terraformersmc") }
        strict(exclusive, "https://maven.cloverclient.com/releases", "CloverClient") { includeGroup("pl.tomgirl") }
        strict(exclusive, "https://repo.hypixel.net/repository/Hypixel/", "Hypixel") { includeGroup("net.hypixel") }
        // the Polyfrost Maven has copies of these too
        val mixinSquared = listOf(
            maven(url = "https://repo.polyfrost.org/releases", name = "PolyfrostBawnortonMirror"),
            maven(url = "https://maven.bawnorton.com/releases", name = "Bawnorton"),
        )
        scoped(exclusive, mixinSquared) { includeGroupAndSubgroups("com.github.bawnorton") }
        strict(exclusive, "https://maven.parchmentmc.org", "ParchmentMC") { includeGroup("org.parchmentmc.data") }
        strict(exclusive, "https://maven.gegy.dev/releases", "Gegy") { includeGroup("dev.lambdaurora") }
        strict(exclusive, "https://www.cursemaven.com", "CurseForge") { includeGroup("curse.maven") }
        strict(exclusive, "https://api.modrinth.com/maven", "Modrinth") { includeGroup("maven.modrinth") }
        scoped(exclusive, listOf(google())) { includeGroupAndSubgroups("androidx") }
        if (lwjglFromCentral) {
            scoped(exclusive, listOf(mavenCentral { name = "MavenCentralLWJGL" })) { includeGroup("org.lwjgl") }
        }
        maven(url = "https://central.sonatype.com/repository/maven-snapshots", name = "SonatypeSnapshots").mavenContent {
            snapshotsOnly()
            includeGroup("net.kyori")
        }
        mavenCentral()
        maven(url = "https://redirector.kotlinlang.org/maven/compose-dev", name = "ComposeDev")
            .content { includeGroup("org.jetbrains.skiko") }
    }

    /**
     * Limits the repositories Loom and Ploceus add to [repositories] to what only they have. Unfiltered, Gradle asks
     * Mojang's library repository for every dependency, and Maven Central for Loom's own local artifacts.
     */
    fun restrictLoom(repositories: RepositoryHandler) = with(repositories) {
        // the same servers as FabricMC, OrnitheMC and mavenCentral() above
        removeIf { it.name in LOOM_DUPLICATES }
        exclusiveContent {
            forRepositories(getByName("LoomLocalRemappedMods"))
            filter { includeGroupAndSubgroups("remapped") }
        }
        exclusiveContent {
            forRepositories(getByName("LoomGlobalMinecraft"), getByName("LoomLocalMinecraft"))
            filter {
                includeGroup("net.minecraft")
                includeGroup("loom")
            }
        }
        val mojang = getByName("Mojang")
        exclusiveContent {
            forRepositories(mojang)
            filter { MOJANG_ONLY.forEach { includeGroup(it) } }
        }
        mojang.content {
            // natives and patched builds next to the ones on Maven Central
            includeGroup("org.lwjgl")
            includeModule("com.ibm.icu", "icu4j-core-mojang")
            includeVersionByRegex(".*", ".*", ".*mojang.*")
        }
        matching { it.name == "Quilt" }.configureEach { content { includeGroupAndSubgroups("org.quiltmc") } }
        matching { it.name == "Forge" }.configureEach { content { includeGroupAndSubgroups("net.minecraftforge") } }
    }

    /**
     * Stops Gradle from asking Maven Central for what ModDevGradle's own [repositories] have.
     */
    fun restrictModDev(repositories: RepositoryHandler) {
        repositories.getByName("MavenRepo").content {
            listOf("cpw.mods", "net.minecraftforge", "net.neoforged").forEach { excludeGroupAndSubgroups(it) }
        }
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
