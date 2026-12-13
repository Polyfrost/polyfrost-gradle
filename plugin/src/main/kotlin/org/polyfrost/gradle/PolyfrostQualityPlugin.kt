package org.polyfrost.gradle

import dev.kikugie.stonecutter.build.StonecutterBuildExtension
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.polyfrost.gradle.features.CheckLifecycleFeature
import org.polyfrost.gradle.features.FormatFeature
import org.polyfrost.gradle.features.QualityFeature
import org.polyfrost.gradle.features.QualityTarget
import org.polyfrost.gradle.features.lifecycle.RootRepositories

abstract class PolyfrostStandaloneExtension @Inject constructor(objects: ObjectFactory) {
    val modId: Property<String> = objects.property(String::class.java)
    val lint: LintSpec = objects.newInstance(LintSpec::class.java)
    val release: ReleaseSpec = objects.newInstance(ReleaseSpec::class.java)

    fun lint(action: Action<LintSpec>) = action.execute(lint)

    fun release(action: Action<ReleaseSpec>) = action.execute(release)
}

class PolyfrostQualityPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        Standalone.requireAlone(project, ID)
        val ext = Standalone.extension(project)
        RootRepositories.configure(project)
        PolyCheck.registerStandalone(project)

        val root = project == project.rootProject
        val tier = if (root) CheckTier.SOURCE else CheckTier.NODE
        val sc = project.extensions.findByType(StonecutterBuildExtension::class.java)
        val target = QualityTarget(
            ext.modId,
            sc?.current?.version,
            { predicate -> sc != null && sc.eval(sc.current.version, predicate) },
            sc == null || sc.active?.project == sc.current.project || PolyCheck.allNodesRequested(project),
            sc == null || sc.active?.project == sc.current.project,
            ext.lint,
            ::catalogValue,
        )
        CheckLifecycleFeature.configureDetektSarif(project)
        project.pluginManager.withPlugin(JAVA) {
            QualityFeature.configure(project, target) { detekt -> PolyCheck.check(project, detekt, tier) }
        }
        if (sc == null) {
            FormatFeature.configureProjectSpotless(project, tier)
            val sources = project.fileTree("src") { include("**/*.java", "**/*.kt") }
            PolyCheck.check(project, QualityFeature.registerWildcardImports(project, sources), tier)
        }
        if (root) FormatFeature.configureEditorconfig(project)
    }

    private fun catalogValue(key: String): String = Catalog.default.string(key)
        ?: throw GradleException("The polyfrost-gradle catalog has no $key. Rebuild or reinstall the plugin.")

    companion object {
        const val ID = "org.polyfrost.quality"
        private const val JAVA = "java"
    }
}

object Standalone {
    const val EXTENSION = "polyfrost"

    fun extension(project: Project): PolyfrostStandaloneExtension =
        project.extensions.findByType(PolyfrostStandaloneExtension::class.java)
            ?: project.extensions.create(EXTENSION, PolyfrostStandaloneExtension::class.java)

    private val modPlugins = listOf("org.polyfrost.mod", "org.polyfrost.mod.root")
    private val standalonePlugins = listOf(PolyfrostQualityPlugin.ID, PolyfrostReleasePlugin.ID)

    fun requireAlone(project: Project, id: String) {
        val clash = modPlugins.firstOrNull(project.pluginManager::hasPlugin) ?: return
        throw GradleException("$id is already part of $clash, so ${project.path} must not apply both. Remove id(\"$id\").")
    }

    fun rejectStandalone(project: Project, id: String) {
        val clash = standalonePlugins.firstOrNull(project.pluginManager::hasPlugin) ?: return
        throw GradleException("$id already includes $clash, so ${project.path} must not apply both. Remove id(\"$clash\").")
    }
}
