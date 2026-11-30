package org.polyfrost.gradle

import javax.inject.Inject
import org.gradle.api.GradleException
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty

abstract class PolyfrostSettingsExtension @Inject constructor(objects: ObjectFactory) {
    val minecraft: ListProperty<String> = objects.listProperty(String::class.java).convention(DEFAULT_MINECRAFT)

    val loaders: ListProperty<String> = objects.listProperty(String::class.java).convention(DEFAULT_LOADERS)

    val excluded: SetProperty<String> = objects.setProperty(String::class.java).convention(emptySet())

    val versions: MapProperty<String, String> =
        objects.mapProperty(String::class.java, String::class.java).convention(
            minecraft.zip(loaders) { versions, ids -> nodes(versions, ids) }.zip(excluded) { nodes, skip -> nodes - skip },
        )

    val vcsVersion: Property<String> = objects.property(String::class.java)
        .convention(versions.map { newestFabricNode(it) })

    fun versions(nodes: Map<String, String>) {
        versions.set(LinkedHashMap(nodes))
    }

    fun versions(vararg nodes: String) {
        versions.set(nodes.associateWith { ModLoader.minecraftOf(it) })
    }

    fun minecraft(vararg versions: String) {
        minecraft.set(versions.toList())
    }

    fun exclude(vararg nodes: String) {
        excluded.addAll(*nodes)
    }

    fun loaders(vararg ids: String) {
        val unknown = ids.filter { ModLoader.fromId(it) == null }
        if (unknown.isNotEmpty()) {
            throw GradleException(
                "polyfrost { loaders(...) } in settings.gradle.kts names ${unknown.joinToString { "\"$it\"" }}, " +
                    "which polyfrost-gradle does not build for. Use any of ${ModLoader.ids.joinToString { "\"$it\"" }}.",
            )
        }
        loaders.set(ids.distinct())
    }

    companion object {
        const val ORNITHE_VERSION = "1.8.9"
        const val FORGE_VERSION = "1.20.1"

        val DEFAULT_MINECRAFT: List<String> = listOf(
            ORNITHE_VERSION,
            "1.21.1",
            "1.21.4",
            "1.21.5",
            "1.21.8",
            "1.21.10",
            "1.21.11",
            "26.1",
            "26.2",
            "26.3",
        )

        val DEFAULT_LOADERS: List<String> = listOf(ModLoader.ORNITHE.id, ModLoader.FABRIC.id)

        val DEFAULT_VERSIONS: Map<String, String> = nodes(DEFAULT_MINECRAFT, DEFAULT_LOADERS)

        fun nodes(minecraft: List<String>, loaders: List<String>, catalog: Catalog = Catalog.default): Map<String, String> {
            val wanted = loaders.mapNotNull(ModLoader::fromId)
            val nodes = linkedMapOf<String, String>()
            for (version in minecraft) {
                for (loader in wanted) {
                    if (supports(loader, version, catalog)) nodes["$version-${loader.id}"] = version
                }
            }
            return nodes
        }

        fun supports(loader: ModLoader, version: String, catalog: Catalog = Catalog.default): Boolean = when (loader) {
            ModLoader.ORNITHE -> version == ORNITHE_VERSION
            ModLoader.FABRIC -> version != ORNITHE_VERSION
            ModLoader.NEOFORGE -> version != ORNITHE_VERSION && catalog.scopedString(NEOFORGE_KEY, "$version-${loader.id}", version) != null
            ModLoader.FORGE -> version == FORGE_VERSION && catalog.scopedString(FORGE_KEY, "$version-${loader.id}", version) != null
        }

        const val NEOFORGE_KEY = "deps.neoforge"
        const val FORGE_KEY = "deps.forge"

        fun newestFabricNode(nodes: Map<String, String>): String =
            nodes.entries
                .filter { ModLoader.ofNode(it.key) == ModLoader.FABRIC }
                .maxWithOrNull { a, b -> McVersions.compare(a.value, b.value) }
                ?.key
                ?: nodes.keys.lastOrNull().orEmpty()
    }
}
