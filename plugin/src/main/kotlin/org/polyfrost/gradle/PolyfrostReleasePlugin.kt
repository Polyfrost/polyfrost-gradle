package org.polyfrost.gradle

import dev.kikugie.stonecutter.controller.StonecutterControllerExtension
import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.PublishModTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.polyfrost.gradle.features.ChangelogFeature
import org.polyfrost.gradle.features.PublishFeature
import org.polyfrost.gradle.features.ReleaseTagFeature
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.ModPublishSetup
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseType
import org.polyfrost.gradle.features.publish.ReleaseTypes

class PolyfrostReleasePlugin : Plugin<Project> {
    override fun apply(root: Project) {
        if (root != root.rootProject) {
            throw GradleException("$ID belongs in the root project's build file, not ${root.path}. It wires the publish tasks of every project.")
        }
        Standalone.requireAlone(root, ID)
        BuildState.of(root).rootPlugins.add(ID)
        val ext = Standalone.extension(root)
        PolyCheck.registerStandalone(root)

        val lookup = Release.releaseLookup(root)
        Release.warnRenamedProperties(root)
        val version = { Release.standaloneVersion(root) }
        ChangelogFeature.register(root, root.provider { version() })
        PublishFeature.registerPreflight(root, version, lookup)
        ReleaseTagFeature.register(root, ext.release.push, version, lookup)

        val preflight = ":${Release.PREFLIGHT_TASK}"
        root.allprojects {
            val publisher = this
            publisher.pluginManager.withPlugin(MOD_PUBLISH) { wireModPublish(publisher, root, version, lookup, preflight) }
            publisher.pluginManager.withPlugin(STONECUTTER) { orderStonecutter(publisher) }
            PublishFeature.gateMavenPublishing(publisher)
        }
    }

    private fun orderStonecutter(project: Project) {
        project.extensions.findByType(StonecutterControllerExtension::class.java)?.let { controller ->
            controller.tasks {
                order(PublishFeature.PUBLISH_MODRINTH)
                order(PublishFeature.PUBLISH_CURSEFORGE)
            }
            project.subprojects.forEach { node ->
                StandalonePublishing.whenEvaluated(node) {
                    if (!node.pluginManager.hasPlugin(MOD_PUBLISH)) {
                        ModPublishSetup.placeholders(node, node.name)
                        if (PublishFeature.PUBLISH_MODS !in node.tasks.names) {
                            node.tasks.register(PublishFeature.PUBLISH_MODS) {
                                group = "publishing"
                                description = "Does nothing: ${node.name} uploads nothing."
                            }
                        }
                    }
                }
            }
            if (PublishFeature.PUBLISH_MODS !in project.tasks.names) {
                project.tasks.register(PublishFeature.PUBLISH_MODS) {
                    group = "publishing"
                    description = "Runs publishMods on every Stonecutter node under ${project.path}."
                    dependsOn(project.subprojects.map { "${it.path}:${PublishFeature.PUBLISH_MODS}" })
                }
            }
        }
    }

    private fun wireModPublish(publisher: Project, root: Project, version: () -> String, lookup: (String) -> String?, preflight: String) {
        val mpp = publisher.extensions.getByType(ModPublishExtension::class.java)
        mpp.version.convention(publisher.provider { version() })
        mpp.changelog.convention(publisher.provider { ChangelogSections.render(root.rootDir, version()) ?: NO_CHANGELOG })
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
            if (StandalonePublishing.isManaged(publisher)) StandalonePublishing.configureUploads(publisher, root, version(), lookup, mpp)
            if (publisher.parent?.extensions?.findByType(StonecutterControllerExtension::class.java) != null) {
                ModPublishSetup.placeholders(publisher, publisher.name)
            }
        }
        val dryRunReasons = publisher.provider {
            if (StandalonePublishing.isManaged(publisher) || publisher == root) {
                StandalonePublishing.dryRunReasons(root, lookup)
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
        const val ID = "org.polyfrost.release"
        private const val MOD_PUBLISH = "me.modmuss50.mod-publish-plugin"
        private const val STONECUTTER = "dev.kikugie.stonecutter"
        private const val NO_CHANGELOG = "No changelog provided."
    }
}
