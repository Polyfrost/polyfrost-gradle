package org.polyfrost.gradle.features.publish

import java.net.URI
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.publish.PublishingExtension

object PolyfrostMaven {
    const val REPOSITORY = "polyfrost"
    const val RELEASES = "https://repo.polyfrost.org/releases"
    const val URL_PROPERTY = "polyfrost.maven.url"
    const val USERNAME = "polyfrostRepoUsername"
    const val TOKEN = "polyfrostRepoToken"

    data class Target(val url: URI, val dryRun: Boolean, val reason: String?)

    fun target(project: Project, forceDryRun: Boolean): Target {
        val configured = project.providers.gradleProperty(URL_PROPERTY).orNull?.takeIf(String::isNotBlank) ?: RELEASES
        val url = URI(configured)
        if (url.scheme == "file") return Target(url, false, null)
        val missing = listOf(USERNAME, TOKEN).filter { project.providers.gradleProperty(it).orNull.isNullOrBlank() }
        val reason = when {
            forceDryRun -> "-P${PublishTargets.DRY_RUN_PROPERTY}=true is set"
            missing.isNotEmpty() -> "the Gradle properties ${missing.joinToString(" and ")} are not set"
            else -> null
        }
        if (reason == null) return Target(url, false, null)
        val local = project.rootProject.layout.buildDirectory.dir("polyfrost-maven-dry-run").get().asFile.toURI()
        return Target(local, true, reason)
    }

    fun repository(project: Project, target: Target): MavenArtifactRepository {
        val publishing = project.extensions.getByType(PublishingExtension::class.java)
        (publishing.repositories.findByName(REPOSITORY) as? MavenArtifactRepository)?.let { return it }
        return publishing.repositories.maven {
            name = REPOSITORY
            url = target.url
            if (target.url.scheme != "file") {
                credentials {
                    username = project.providers.gradleProperty(USERNAME).orNull
                    password = project.providers.gradleProperty(TOKEN).orNull
                }
            }
        }
    }
}
