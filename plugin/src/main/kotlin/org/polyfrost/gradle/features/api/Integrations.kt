package org.polyfrost.gradle.features.api

import org.gradle.api.GradleException
import org.polyfrost.gradle.ModContext

data class IntegrationDependencies(
    val modId: String,
    val optional: Boolean,
    val api: String,
    val mod: String,
)

object Integrations {
    fun resolve(
        integrations: Map<String, Boolean>,
        mcVersion: String,
        loader: String,
        groups: Map<String, String> = emptyMap(),
        defaultGroup: () -> String = { ModContext.DEFAULT_GROUP },
        version: (String) -> String?,
    ): List<IntegrationDependencies> {
        val versions = integrations.keys.associateWith { version(ApiCoordinates.integrationKey(it))?.trim().orEmpty() }
        val missing = versions.filterValues(String::isEmpty).keys.toList()
        if (missing.isNotEmpty()) throw GradleException(missingMessage(missing, mcVersion))
        return integrations.map { (modId, optional) ->
            val v = versions.getValue(modId)
            val group = groups[modId]?.trim()?.takeIf(String::isNotEmpty) ?: defaultGroup()
            IntegrationDependencies(
                modId,
                optional,
                "$group:${ApiCoordinates.apiArtifactId(modId, mcVersion, loader)}:$v",
                "$group:${ApiCoordinates.modArtifactId(modId, mcVersion, loader)}:$v",
            )
        }
    }

    fun missingMessage(missing: List<String>, mcVersion: String): String {
        val keys = missing.joinToString(", ") { ApiCoordinates.integrationKey(it) }
        val example = missing.joinToString("\n") { "${ApiCoordinates.integrationKey(it)} = \"<version>\"" }
        return "[polyfrost:${ApiRules.INTEGRATION_VERSION}] No version for $keys on Minecraft $mcVersion. " +
            "integration(...) reads the provider's mod.version from stonecutter.properties.toml. " +
            "Add it at the top of the file, or under [\"$mcVersion\"] when it differs per version:\n$example"
    }
}
