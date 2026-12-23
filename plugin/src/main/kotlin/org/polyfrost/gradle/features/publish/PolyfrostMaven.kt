package org.polyfrost.gradle.features.publish

import java.io.File
import java.net.URI
import org.gradle.api.Project
import org.gradle.api.artifacts.repositories.MavenArtifactRepository
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.gradle.authentication.http.BasicAuthentication
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.rootBuildDirectory

object PolyfrostMaven {
    const val REPOSITORY = "polyfrost"
    const val BASE = "https://repo.polyfrost.org"
    const val URL_PROPERTY = "polyfrost.maven.url"
    const val BASE_PROPERTY = "polyfrost.maven.base"
    const val USERNAME = "polyfrost.maven.username"
    const val TOKEN = "polyfrost.maven.token"
    const val DRY_RUN_DIR = "polyfrost-maven-dry-run"

    data class Target(val url: URI, val dryRun: Boolean, val reason: String?)

    /**
     * The URL a repository publishes to: the URL property, else `<base>/<name>` (`<base>/releases` for the default
     * repository). Without a namespace the base defaults to repo.polyfrost.org; with one, it must be set.
     */
    fun url(properties: PolyProperties, name: String? = null): String? {
        properties[URL_PROPERTY]?.takeIf(String::isNotBlank)?.let { return it }
        val base = properties[BASE_PROPERTY]?.trim()?.trimEnd('/')?.takeIf(String::isNotEmpty)
            ?: BASE.takeIf { properties.namespace == null }
            ?: return null
        return "$base/${name ?: "releases"}"
    }

    fun target(project: Project, forceDryRun: Boolean, name: String? = null): Target {
        val properties = PolyProperties.of(project)
        val configured = url(properties, name)
        val url = configured?.let(::URI)
        if (url?.scheme == "file") return Target(url, false, null)
        val reason = if (forceDryRun) "-P${properties.key(PublishTargets.DRY_RUN_PROPERTY)}=true is set" else missingSetup(properties, url != null)
        if (reason == null && url != null) return Target(url, false, null)
        val local = project.rootBuildDirectory.dir(if (name == null) DRY_RUN_DIR else "$DRY_RUN_DIR/$name").asFile.toURI()
        return Target(local, true, reason)
    }

    private fun missingSetup(properties: PolyProperties, hasUrl: Boolean): String? {
        val missing = listOf(USERNAME, TOKEN).filter { properties[it].isNullOrBlank() }.map(properties::key)
        return when {
            !hasUrl -> "neither ${properties.key(URL_PROPERTY)} nor ${properties.key(BASE_PROPERTY)} is set"
            missing.isNotEmpty() -> "the Gradle properties ${missing.joinToString(" and ")} are not set"
            else -> null
        }
    }

    /**
     * Why a publication to [url] only reaches the local dry-run folder, or null when it goes anywhere else.
     */
    fun skipReason(project: Project, url: URI?): String? {
        val dryRunDir = project.rootBuildDirectory.dir(DRY_RUN_DIR).asFile.normalize()
        if (url?.scheme != "file" || !File(url).normalize().startsWith(dryRunDir)) return null
        val properties = PolyProperties.of(project)
        val reason = missingSetup(properties, url(properties) != null) ?: "its repository is the dry-run folder $dryRunDir"
        return "Maven is skipped because $reason."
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
        val properties = PolyProperties.of(project)
        targets.filter { it.second.dryRun }.forEach { (name, target) ->
            val real = url(properties, name.takeUnless { it == REPOSITORY }) ?: "an unset Maven URL"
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
            val properties = PolyProperties.of(project)
            repository.credentials {
                username = properties[USERNAME]
                password = properties[TOKEN]
            }
            if (basicAuth) repository.authentication.create("basic", BasicAuthentication::class.java)
        }
        return repository
    }
}
