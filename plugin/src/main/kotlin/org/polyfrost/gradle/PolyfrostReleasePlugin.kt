package org.polyfrost.gradle

import javax.inject.Inject
import me.modmuss50.mpp.ModPublishExtension
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.configuration.BuildFeatures
import org.polyfrost.gradle.features.ChangelogFeature
import org.polyfrost.gradle.features.PublishFeature
import org.polyfrost.gradle.features.ReleaseTagFeature
import org.polyfrost.gradle.features.publish.GithubRelease
import org.polyfrost.gradle.features.publish.Release

abstract class PolyfrostReleasePlugin @Inject constructor(private val features: BuildFeatures) : Plugin<Project> {
    override fun apply(root: Project) {
        if (root != root.rootProject) {
            throw GradleException("$ID belongs in the root project's build file, not ${root.path}. It wires the publish tasks of every project.")
        }
        Standalone.requireAlone(root, ID)
        val state = BuildState.of(root)
        state.rootPlugins.add(ID)
        val ext = Standalone.extension(root)
        PolyCheck.registerStandalone(root)

        val lookup = Release.releaseLookup(root)
        Release.warnRenamedProperties(root)
        val version = { Release.standaloneVersion(root) }
        state.releaseVersion = root.provider { version() }
        ChangelogFeature.register(root, root.provider { version() })
        PublishFeature.registerPreflight(root, version, lookup)
        ReleaseTagFeature.register(root, ext.release.push, version, lookup)
        root.afterEvaluate { registerGithub(root, version, lookup) }

        root.pluginManager.apply(PolyfrostReleaseProjectPlugin::class.java)
        if (!features.isolatedProjects.active.get()) {
            root.subprojects { pluginManager.apply(PolyfrostReleaseProjectPlugin::class.java) }
        }
        root.gradle.taskGraph.whenReady {
            val missing = root.subprojects.map { it.path } - state.releaseProjects
            if (missing.isNotEmpty()) {
                throw GradleException(
                    "$ID can't check the uploads of ${missing.joinToString()} with isolated projects on. Add this line to settings.gradle.kts:\n" +
                        "gradle.lifecycle.beforeProject { if (path != \":\") pluginManager.apply(\"${PolyfrostReleaseProjectPlugin.ID}\") }",
                )
            }
        }
    }

    private fun registerGithub(root: Project, version: () -> String, lookup: (String) -> String?) {
        if (GithubRelease.TASK in root.tasks.names) return
        val state = BuildState.of(root)
        val targets = Release.targets(root, lookup)
        val ownDryRun = root.extensions.findByType(ModPublishExtension::class.java)?.dryRun?.get() ?: false
        GithubRelease.registerParent(root, targets, version) { lookup("mod.name") ?: Release.standaloneModId(root, lookup) }
        // the root's own uploads keep their dryRun unless a project uploads with publishing { loader }
        root.extensions.findByType(ModPublishExtension::class.java)?.dryRun?.set(root.provider { if (state.managedUploads) targets.dryRun else ownDryRun })
    }

    companion object {
        const val ID = "org.polyfrost.release"
    }
}
