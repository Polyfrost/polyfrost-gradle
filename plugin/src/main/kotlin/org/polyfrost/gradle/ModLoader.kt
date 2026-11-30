package org.polyfrost.gradle

import org.gradle.api.GradleException

enum class ModLoader(val id: String, val displayName: String, val isForgeLike: Boolean) {
    FABRIC("fabric", "Fabric", false),
    ORNITHE("ornithe", "Ornithe", false),
    NEOFORGE("neoforge", "NeoForge", true),
    FORGE("forge", "Forge", true),
    ;

    override fun toString(): String = id

    companion object {
        val ids: List<String> get() = entries.map { it.id }

        fun fromId(id: String): ModLoader? = entries.firstOrNull { it.id == id }

        fun ofNode(node: String): ModLoader? = if ('-' in node) fromId(node.substringAfterLast('-')) else null

        fun minecraftOf(node: String): String = if (ofNode(node) != null) node.substringBeforeLast('-') else node

        fun requireNode(node: String): ModLoader = ofNode(node) ?: throw GradleException(
            "Stonecutter node \"$node\" does not end in a mod loader, so polyfrost-gradle cannot tell what to build it for. " +
                "Name every node <minecraft version>-<loader>, e.g. 1.21.11-fabric or 1.8.9-ornithe, in polyfrost { versions(...) } " +
                "in settings.gradle.kts and in stonecutter active \"...\". The loader is one of ${ids.joinToString()}.",
        )
    }
}
