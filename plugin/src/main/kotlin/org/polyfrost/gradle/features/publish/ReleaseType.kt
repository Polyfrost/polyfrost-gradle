package org.polyfrost.gradle.features.publish

import org.gradle.api.GradleException

enum class ReleaseType { STABLE, BETA, ALPHA }

object ReleaseTypes {
    fun parse(name: String): ReleaseType = ReleaseType.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
        ?: throw GradleException(
            "polyfrost { publishing { releaseType } } is \"$name\", which is not a release type. " +
                "Use ${ReleaseType.entries.joinToString { "\"${it.name.lowercase()}\"" }}, or leave it unset to take the type from mod.version.",
        )

    fun of(version: String): ReleaseType {
        val preRelease = version.substringBefore('+').substringAfter('-', "").lowercase()
        return when {
            preRelease.isEmpty() -> ReleaseType.STABLE
            "alpha" in preRelease -> ReleaseType.ALPHA
            else -> ReleaseType.BETA
        }
    }
}
