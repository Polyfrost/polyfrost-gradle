package org.polyfrost.gradle.features.api

import com.google.gson.JsonObject
import com.google.gson.JsonParser

object IntegrationMetadata {
    private val SOFT_KEYS = listOf("recommends", "suggests")

    fun problems(modJson: String, integrations: Map<String, Boolean>): List<String> {
        if (integrations.isEmpty()) return emptyList()
        val root = JsonParser.parseString(modJson).takeIf { it.isJsonObject }?.asJsonObject
            ?: return listOf("fabric.mod.json is not a JSON object, so the integrations cannot be checked. Fix the file first.")
        val depends = keys(root, "depends")
        val soft = SOFT_KEYS.flatMap { keys(root, it) }.toSet()
        return integrations.mapNotNull { (modId, optional) ->
            when {
                optional && modId in depends ->
                    "[polyfrost:${ApiRules.INTEGRATION_DEPENDS}] integration(\"$modId\", optional = true) is optional, but fabric.mod.json lists $modId under \"depends\", " +
                        "so the mod cannot load without it. Move $modId to \"suggests\", or drop optional = true."
                !optional && modId !in depends ->
                    "[polyfrost:${ApiRules.INTEGRATION_DEPENDS}] integration(\"$modId\") is required, but fabric.mod.json does not list $modId under \"depends\"" +
                        (if (modId in soft) " (only under \"recommends\" or \"suggests\")" else "") +
                        ". Add \"$modId\": \">=<version>\" to \"depends\", or use integration(\"$modId\", optional = true)."
                else -> null
            }
        }
    }

    private fun keys(root: JsonObject, name: String): Set<String> =
        root.get(name)?.takeIf { it.isJsonObject }?.asJsonObject?.keySet().orEmpty()
}
