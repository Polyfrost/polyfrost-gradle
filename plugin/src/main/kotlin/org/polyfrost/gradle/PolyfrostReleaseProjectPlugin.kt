package org.polyfrost.gradle

import dev.kikugie.stonecutter.controller.StonecutterControllerExtension
import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.MppPlugin
import me.modmuss50.mpp.PublishModTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.polyfrost.gradle.features.PublishFeature
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.ModPublishSetup
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseType
import org.polyfrost.gradle.features.publish.ReleaseTypes

// isolated projects forbid org.polyfrost.release to set up the other projects from the root, so each one applies this
class PolyfrostReleaseProjectPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val state = BuildState.of(project)
        val version = state.releaseVersion ?: throw GradleException(
            "$ID needs id(\"${PolyfrostReleasePlugin.ID}\") in the root project's build file, which applies this plugin to the root itself.",
        )
        state.releaseProjects.add(project.path)
        project.pluginManager.withPlugin(MOD_PUBLISH) { wireModPublish(project, version::get) }
        project.pluginManager.withPlugin(STONECUTTER) { orderStonecutter(project) }
        StandalonePublishing.whenEvaluated(project) {
            if (project.path in state.releaseNodes && !project.pluginManager.hasPlugin(MOD_PUBLISH)) {
                ModPublishSetup.placeholders(project, project.name)
                if (PublishFeature.PUBLISH_MODS !in project.tasks.names) {
                    project.tasks.register(PublishFeature.PUBLISH_MODS) {
                        group = "publishing"
                        description = "Does nothing: ${project.name} uploads nothing."
                    }
                }
            }
        }
        PublishFeature.gateUploads(project)
    }

    private fun orderStonecutter(project: Project) {
        val controller = project.extensions.findByType(StonecutterControllerExtension::class.java) ?: return
        val nodes = project.subprojects.map { it.path }
        BuildState.of(project).releaseNodes.addAll(nodes)
        controller.tasks {
            order(PublishFeature.PUBLISH_MODRINTH)
            order(PublishFeature.PUBLISH_CURSEFORGE)
        }
        // brings its own publishMods, which the root's GitHub release needs when the root is the controller
        project.pluginManager.apply(MppPlugin::class.java)
        project.tasks.named(PublishFeature.PUBLISH_MODS) {
            description = "Runs publishMods on every Stonecutter node under ${project.path}."
            dependsOn(nodes.map { "$it:${PublishFeature.PUBLISH_MODS}" })
        }
    }

    private fun wireModPublish(publisher: Project, version: () -> String) {
        val lookup = Release.releaseLookup(publisher)
        val preflight = ":${Release.PREFLIGHT_TASK}"
        val mpp = publisher.extensions.getByType(ModPublishExtension::class.java)
        mpp.version.convention(publisher.provider { version() })
        mpp.changelog.convention(publisher.provider { ChangelogSections.render(publisher.rootDir, version()) ?: NO_CHANGELOG })
        mpp.type.convention(
            publisher.provider {
                when (ReleaseTypes.of(version())) {
                    ReleaseType.STABLE -> mpp.STABLE
                    ReleaseType.BETA -> mpp.BETA
                    ReleaseType.ALPHA -> mpp.ALPHA
                }
            },
        )
        StandalonePublishing.whenEvaluated(publisher) {
            if (StandalonePublishing.isManaged(publisher)) StandalonePublishing.configureUploads(publisher, version(), lookup, mpp)
            if (publisher.path in BuildState.of(publisher).releaseNodes) {
                ModPublishSetup.placeholders(publisher, publisher.name)
            }
        }
        val dryRunReasons = publisher.provider {
            if (StandalonePublishing.isManaged(publisher) || publisher == publisher.rootProject) {
                Release.targets(publisher, lookup).reasons
            } else {
                listOf("dryRun is set in publishMods { }")
            }
        }
        publisher.tasks.withType(PublishModTask::class.java).configureEach {
            val task = this
            val changelogOut = publisher.layout.buildDirectory.file("publishMods/${task.name}-changelog.md")
            val forcedDryRun = publisher.provider { Release.flag(publisher, PublishTargets.DRY_RUN_PROPERTY) }
            val dryRunKey = PolyProperties.key(publisher, PublishTargets.DRY_RUN_PROPERTY)
            dependsOn(preflight)
            doFirst {
                if (forcedDryRun.get() && !task.dryRun.get()) {
                    throw GradleException(
                        "-P$dryRunKey=true is set, but ${task.path} would upload for real. " +
                            "Make publishMods { dryRun } follow that property, or drop it to publish.",
                    )
                }
                PublishFeature.reportDryRun(task, dryRunReasons.get(), changelogOut.get().asFile)
            }
        }
        publisher.tasks.matching { it.name == PublishFeature.PUBLISH_MODS }.configureEach { dependsOn(preflight) }
    }

    companion object {
        const val ID = "org.polyfrost.release.project"
        private const val MOD_PUBLISH = "me.modmuss50.mod-publish-plugin"
        private const val STONECUTTER = "dev.kikugie.stonecutter"
        private const val NO_CHANGELOG = "No changelog provided."
    }
}
