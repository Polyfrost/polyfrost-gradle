package org.polyfrost.gradle

import dev.kikugie.stonecutter.settings.StonecutterSettingsExtension
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.initialization.Settings
import org.polyfrost.gradle.features.PublishFeature

class PolyfrostSettingsPlugin : Plugin<Settings> {
    override fun apply(settings: Settings) {
        val ext = settings.extensions.create(EXTENSION, PolyfrostSettingsExtension::class.java)
        settings.gradle.settingsEvaluated { configureTree(this, ext) }
        settings.pluginManager.apply(STONECUTTER)
        settings.gradle.beforeProject {
            rejectPinnedLoom(this)
            afterEvaluate { rejectPinnedLoom(this) }
        }
        settings.gradle.lifecycle.beforeProject {
            BuildState.of(this).settingsPlugin = true
            BuildState.of(this).configuredProjects.add(path)
            // empty for the root project itself, whose publish tasks org.polyfrost.mod.root gates
            if (PolyfrostRootPlugin.ID in BuildState.of(this).rootPlugins) PublishFeature.gateUploads(this)
        }
        settings.pluginManager.apply(LOOM_BACK_COMPAT)
        settings.pluginManager.apply(FOOJAY)
    }

    private fun configureTree(settings: Settings, ext: PolyfrostSettingsExtension) {
        val stonecutter = settings.extensions.getByType(StonecutterSettingsExtension::class.java)
        val nodes = ext.versions.get()
        if (nodes.isEmpty()) {
            throw GradleException(
                "polyfrost { versions() } in settings.gradle.kts lists no nodes. " +
                    "List at least one, e.g. versions(mapOf(\"26.3-fabric\" to \"26.3\")), or remove the call to build the standard set.",
            )
        }
        nodes.keys.forEach { ModLoader.requireNode(it) }
        val legacyForgeLike = nodes.filter { (node, minecraft) ->
            ModLoader.ofNode(node)?.isForgeLike == true && minecraft == PolyfrostSettingsExtension.ORNITHE_VERSION
        }.keys
        if (legacyForgeLike.isNotEmpty()) {
            throw GradleException(
                "polyfrost { versions(...) } lists ${legacyForgeLike.joinToString()}, but polyfrost-gradle builds " +
                    "${PolyfrostSettingsExtension.ORNITHE_VERSION} on Ornithe only. Use ${PolyfrostSettingsExtension.ORNITHE_VERSION}-ornithe instead.",
            )
        }
        val modernForge = nodes.filter { (node, minecraft) ->
            ModLoader.ofNode(node) == ModLoader.FORGE && minecraft != PolyfrostSettingsExtension.FORGE_VERSION
        }.keys
        if (modernForge.isNotEmpty()) {
            throw GradleException(
                "polyfrost { versions(...) } lists ${modernForge.joinToString()}, but polyfrost-gradle builds Forge on " +
                    "${PolyfrostSettingsExtension.FORGE_VERSION} only. Use NeoForge for newer versions, e.g. " +
                    "${modernForge.first().substringBeforeLast('-')}-neoforge.",
            )
        }
        val vcs = ext.vcsVersion.get()
        if (vcs !in nodes) {
            throw GradleException(
                "vcsVersion \"$vcs\" is not one of the listed nodes ${nodes.keys.joinToString()}. " +
                    "Set polyfrost { vcsVersion = \"<minecraft version>-<loader>\" } to one of them.",
            )
        }
        stonecutter.create(settings.rootProject) {
            nodes.forEach { (node, minecraft) -> version(node, minecraft) }
            vcsVersion.set(vcs)
        }
        if (stonecutter.properties.getOrNull(LOOM_VERSION_KEY) != null) throw pinnedLoom("the build")
        val name = stonecutter.properties.getOrNull("mod.name")
            ?: throw GradleException(
                "stonecutter.properties.toml has no mod.name. Add mod.name = \"<Display Name>\" at the top of it; " +
                    "it names the root project and the mod.",
            )
        settings.rootProject.name = name
    }

    private fun rejectPinnedLoom(project: Project) {
        if (project.extensions.extraProperties.has(LOOM_VERSION_KEY)) throw pinnedLoom(project.path)
    }

    private fun pinnedLoom(where: String): GradleException =
        GradleException(
            "$LOOM_VERSION_KEY is set for $where, but polyfrost-gradle already ships Fabric Loom " +
                "${PluginInfo.loomVersion}. Remove $LOOM_VERSION_KEY from stonecutter.properties.toml or gradle.properties; " +
                "to change Loom, update the polyfrost-gradle version instead.",
        )

    companion object {
        const val EXTENSION = "polyfrost"
        const val STONECUTTER = "dev.kikugie.stonecutter"
        const val LOOM_BACK_COMPAT = "dev.kikugie.loom-back-compat"
        const val FOOJAY = "org.gradle.toolchains.foojay-resolver-convention"
        const val LOOM_VERSION_KEY = "loomx.loom_version"
    }
}
