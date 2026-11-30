package org.polyfrost.gradle

import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.PublishModTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.polyfrost.gradle.features.ChangelogFeature
import org.polyfrost.gradle.features.PublishFeature
import org.polyfrost.gradle.features.ReleaseTagFeature
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseType
import org.polyfrost.gradle.features.publish.ReleaseTypes

class PolyfrostReleasePlugin : Plugin<Project> {
    override fun apply(root: Project) {
        if (root != root.rootProject) {
            throw GradleException("$ID belongs in the root project's build file, not ${root.path}. It wires the publish tasks of every project.")
        }
        Standalone.requireAlone(root, ID)
        val ext = Standalone.extension(root)
        PolyCheck.registerStandalone(root)

        val lookup = Release.standaloneLookup(root)
        val version = { Release.standaloneVersion(root) }
        ChangelogFeature.register(root, root.provider { version() })
        PublishFeature.registerPreflight(root, version, lookup)
        ReleaseTagFeature.register(root, ext.release.push, version, lookup, lookupAlways = false)

        val preflight = ":${Release.PREFLIGHT_TASK}"
        root.allprojects {
            val publisher = this
            publisher.pluginManager.withPlugin(MOD_PUBLISH) { wireModPublish(publisher, root, version, preflight) }
            publisher.tasks.withType(PublishToMavenRepository::class.java).configureEach { dependsOn(preflight) }
        }
    }

    private fun wireModPublish(publisher: Project, root: Project, version: () -> String, preflight: String) {
        val mpp = publisher.extensions.getByType(ModPublishExtension::class.java)
        mpp.version.convention(publisher.provider { version() })
        mpp.changelog.convention(publisher.provider { ChangelogSections.render(root, version()) ?: NO_CHANGELOG })
        mpp.type.convention(
            publisher.provider {
                when (ReleaseTypes.of(version())) {
                    ReleaseType.STABLE -> mpp.STABLE
                    ReleaseType.BETA -> mpp.BETA
                    ReleaseType.ALPHA -> mpp.ALPHA
                }
            },
        )
        publisher.tasks.withType(PublishModTask::class.java).configureEach {
            val task = this
            dependsOn(preflight)
            doFirst { PublishFeature.reportDryRun(task, listOf("dryRun is set in publishMods { }")) }
        }
        publisher.tasks.matching { it.name == PublishFeature.PUBLISH_MODS }.configureEach { dependsOn(preflight) }
    }

    companion object {
        const val ID = "org.polyfrost.release"
        private const val MOD_PUBLISH = "me.modmuss50.mod-publish-plugin"
        private const val NO_CHANGELOG = "No changelog provided."
    }
}
