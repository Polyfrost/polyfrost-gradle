package org.polyfrost.gradle.features.publish

enum class ReleaseType { STABLE, BETA, ALPHA }

object ReleaseTypes {
    fun of(version: String): ReleaseType {
        val preRelease = version.substringBefore('+').substringAfter('-', "").lowercase()
        return when {
            preRelease.isEmpty() -> ReleaseType.STABLE
            "alpha" in preRelease -> ReleaseType.ALPHA
            else -> ReleaseType.BETA
        }
    }
}
