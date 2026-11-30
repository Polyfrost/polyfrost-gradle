package org.polyfrost.gradle.features.publish

import org.gradle.api.GradleException
import org.polyfrost.gradle.McVersions

object ReleaseNames {
    const val DEFAULT_NAME = "{name} {version} ({loader} {minecraft})"
    const val DEFAULT_VERSION = "{version}+{mc}-{loaderId}"
    const val DEFAULT_ARTIFACT_ID = "{id}-{mc}-{loaderId}"
    const val DEFAULT_MAVEN_VERSION = "{version}"
    const val RULE = "publish.release-name"

    val tokens: List<String> = listOf("id", "name", "version", "loader", "loaderId", "minecraft", "mc")

    private val token = Regex("""\{([A-Za-z]+)}""")

    fun minecraftLabel(releases: List<String>, node: String): String {
        val sorted = releases.distinct().sortedWith(McVersions::compare)
        return when (sorted.size) {
            0 -> node
            1 -> sorted.single()
            else -> "${sorted.first()}-${sorted.last()}"
        }
    }

    fun render(template: String, values: Map<String, String>, setting: String): String {
        val unknown = token.findAll(template).map { it.groupValues[1] }.filter { it !in values }.distinct().toList()
        if (unknown.isNotEmpty()) {
            throw GradleException(
                "[polyfrost:$RULE] polyfrost { publishing { $setting } } uses ${unknown.joinToString { "{$it}" }}, which is not a release name token. " +
                    "Use ${tokens.joinToString { "{$it}" }}.",
            )
        }
        val rendered = token.replace(template) { values.getValue(it.groupValues[1]) }.trim()
        if (rendered.isEmpty()) {
            throw GradleException("[polyfrost:$RULE] polyfrost { publishing { $setting } } renders to an empty name. Put at least {version} in it.")
        }
        return rendered
    }
}
