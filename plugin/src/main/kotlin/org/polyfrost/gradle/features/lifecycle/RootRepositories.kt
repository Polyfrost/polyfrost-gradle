package org.polyfrost.gradle.features.lifecycle

import org.gradle.api.Project
import org.polyfrost.gradle.ModRepositories

object RootRepositories {
    private const val CENTRAL = "PolyfrostRootMavenCentral"

    fun configure(project: Project) {
        if (project.repositories.findByName(CENTRAL) == null) addTo(project)
    }

    private fun addTo(project: Project) = with(project.repositories) {
        val local = mavenLocal { name = "PolyfrostRootMavenLocal" }
        val releases = maven {
            name = "PolyfrostRootReleases"
            setUrl("https://repo.polyfrost.org/releases")
        }
        val snapshots = maven {
            name = "PolyfrostRootSnapshots"
            setUrl("https://repo.polyfrost.org/snapshots")
        }
        exclusiveContent {
            forRepositories(local, releases, snapshots)
            filter { includeGroupAndSubgroups("org.polyfrost") }
        }
        maven {
            name = CENTRAL
            setUrl(ModRepositories.MAVEN_CENTRAL)
        }
    }
}
