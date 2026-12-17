package org.polyfrost.gradle.features.publish

import java.net.URI
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.authentication.http.BasicAuthentication

object PolyfrostMaven {
    const val REPOSITORY = "polyfrost"
    const val BASE = "https://repo.polyfrost.org"
    const val RELEASES = "$BASE/releases"
    const val URL_PROPERTY = "polyfrost.maven.url"
    const val USERNAME = "polyfrost.maven.username"
    const val TOKEN = "polyfrost.maven.token"
    const val DRY_RUN_DIR = "polyfrost-maven-dry-run"

    data class Target(val url: URI, val dryRun: Boolean, val reason: String?)

    fun target(project: Project, forceDryRun: Boolean, name: String? = null): Target {
        val configured = project.providers.gradleProperty(URL_PROPERTY).orNull?.takeIf(String::isNotBlank)
            ?: name?.let { "$BASE/$it" }
            ?: RELEASES
        val url = URI(configured)
        if (url.scheme == "file") return Target(url, false, null)
        val missing = listOf(USERNAME, TOKEN).filter { project.providers.gradleProperty(it).orNull.isNullOrBlank() }
        val reason = when {
            forceDryRun -> "-P${PublishTargets.DRY_RUN_PROPERTY}=true is set"
            missing.isNotEmpty() -> "the Gradle properties ${missing.joinToString(" and ")} are not set"
            else -> null
        }
        if (reason == null) return Target(url, false, null)
        val local = project.rootProject.layout.buildDirectory.dir(if (name == null) DRY_RUN_DIR else "$DRY_RUN_DIR/$name").get().asFile.toURI()
        return Target(local, true, reason)
    }

    fun names(names: List<String>): List<String> = names.map(String::trim).filter(String::isNotEmpty).distinct()

    fun configureRepositories(project: Project, names: List<String>, forceDryRun: Boolean): List<Pair<String, Target>> {
        val clean = names(names)
        val targets = if (clean.isEmpty()) {
            listOf(REPOSITORY to target(project, forceDryRun))
        } else {
            clean.map { it to target(project, forceDryRun, it) }
        }
        targets.forEach { (name, target) -> repository(project, target, name, basicAuth = clean.isNotEmpty()) }
        return targets
    }

    fun logDryRuns(project: Project, targets: List<Pair<String, Target>>) {
        val override = project.providers.gradleProperty(URL_PROPERTY).orNull?.takeIf(String::isNotBlank)
        targets.filter { it.second.dryRun }.forEach { (name, target) ->
            val real = override ?: if (name == REPOSITORY) RELEASES else "$BASE/$name"
            val suffix = "To${name.replaceFirstChar(Char::uppercaseChar)}Repository"
            project.tasks.withType(PublishToMavenRepository::class.java).matching { it.name.endsWith(suffix) }.configureEach {
                doFirst { logger.lifecycle("Maven dry run (${target.reason}): $path publishes to ${target.url} instead of $real.") }
            }
        }
    }

    fun repository(project: Project, target: Target, name: String = REPOSITORY, basicAuth: Boolean = false): MavenArtifactRepository {
        val publishing = project.extensions.getByType(PublishingExtension::class.java)
        val repository = publishing.repositories.findByName(name) as? MavenArtifactRepository
            ?: publishing.repositories.maven { this.name = name }
        repository.url = target.url
        repository.authentication.clear()
        if (target.url.scheme != "file") {
            repository.credentials {
                username = project.providers.gradleProperty(USERNAME).orNull
                password = project.providers.gradleProperty(TOKEN).orNull
            }
            if (basicAuth) repository.authentication.create("basic", BasicAuthentication::class.java)
        }
        return repository
    }
}
