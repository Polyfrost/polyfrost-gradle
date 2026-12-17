package org.polyfrost.gradle

import javax.inject.Inject
import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.MppPlugin
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.polyfrost.gradle.features.publish.GithubRelease
import org.polyfrost.gradle.features.publish.ModPublishSetup
import org.polyfrost.gradle.features.publish.PlatformInputs
import org.polyfrost.gradle.features.publish.PolyfrostMaven
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseNames
import org.polyfrost.gradle.features.publish.ReleaseType
import org.polyfrost.gradle.features.publish.ReleaseTypes

abstract class StandalonePublishingSpec @Inject constructor(objects: ObjectFactory) {
    val file: RegularFileProperty = objects.fileProperty()
    val sourcesFile: RegularFileProperty = objects.fileProperty()
    val loader: Property<String> = objects.property(String::class.java)
    val minecraftVersions: ListProperty<String> = objects.listProperty(String::class.java)
    val displayName: Property<String> = objects.property(String::class.java).convention(ReleaseNames.DEFAULT_NAME)
    val versionNumber: Property<String> = objects.property(String::class.java).convention(ReleaseNames.DEFAULT_VERSION)
    val releaseType: Property<String> = objects.property(String::class.java)
    val fabricApi: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)
    val mavenRepositories: ListProperty<String> = objects.listProperty(String::class.java)
    val modrinth: PlatformSpec = objects.newInstance(PlatformSpec::class.java)
    val curseforge: PlatformSpec = objects.newInstance(PlatformSpec::class.java)

    fun minecraftVersions(vararg versions: String) {
        minecraftVersions.addAll(*versions)
    }

    fun mavenRepositories(vararg names: String) {
        mavenRepositories.addAll(*names)
    }

    fun modrinth(action: Action<PlatformSpec>) = action.execute(modrinth)

    fun curseforge(action: Action<PlatformSpec>) = action.execute(curseforge)
}

object StandalonePublishing {
    private const val ACTIVE = "polyfrost.standalonePublishing"
    private const val MAVEN_PUBLISH = "maven-publish"
    private const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"
    private const val MOD_ROOT = "org.polyfrost.mod.root"

    fun activate(project: Project, ext: PolyfrostStandaloneExtension) {
        val rootPlugins = project.rootProject.pluginManager
        val where = "polyfrost { publishing { } } in ${project.path}"
        if (!rootPlugins.hasPlugin(PolyfrostReleasePlugin.ID) && !rootPlugins.hasPlugin(MOD_ROOT)) {
            throw GradleException(
                "$where needs id(\"${PolyfrostReleasePlugin.ID}\") in the root project's build file, " +
                    "which sets up the uploads and the release checks.",
            )
        }
        if (ext.publishing.loader.isPresent) {
            if (!rootPlugins.hasPlugin(PolyfrostReleasePlugin.ID)) {
                throw GradleException(
                    "$where sets a loader, but this is a mod build: the Stonecutter nodes already upload the mod. " +
                        "Use publishing { } here only for mavenRepositories.",
                )
            }
            project.pluginManager.apply(MppPlugin::class.java)
        }
        val extra = project.extensions.extraProperties
        if (extra.has(ACTIVE)) return
        extra.set(ACTIVE, true)
        whenEvaluated(project) {
            project.pluginManager.withPlugin(MAVEN_PUBLISH) { configureMaven(project, ext.publishing) }
        }
    }

    fun isManaged(project: Project): Boolean =
        project.extensions.findByType(PolyfrostStandaloneExtension::class.java)?.publishing?.loader?.isPresent == true

    fun configureUploads(publisher: Project, root: Project, version: String, lookup: (String) -> String?, mpp: ModPublishExtension) {
        val spec = publisher.extensions.getByType(PolyfrostStandaloneExtension::class.java).publishing
        val where = "polyfrost { publishing { } } in ${publisher.path}"
        val loaderId = spec.loader.get().trim()
        val loader = ModLoader.fromId(loaderId)
            ?: throw GradleException("$where sets loader = \"$loaderId\", which is not a mod loader. Use one of ${ModLoader.ids.joinToString()}.")
        val releases = spec.minecraftVersions.get().map(String::trim).filter(String::isNotEmpty).distinct()
        if (releases.isEmpty()) {
            throw GradleException("$where lists no Minecraft versions. Add minecraftVersions(\"...\") with every version the jar runs on.")
        }
        if (!spec.file.isPresent) {
            throw GradleException("$where has no file to upload. Set file to the mod jar, for example file = tasks.jar.flatMap { it.archiveFile }.")
        }
        val targets = Release.targets(root, lookup)
        val rootExt = root.extensions.findByType(PolyfrostStandaloneExtension::class.java)
        val modId = lookup("mod.id") ?: rootExt?.modId?.orNull ?: root.name
        val values = mapOf(
            "id" to modId,
            "name" to (lookup("mod.name") ?: modId),
            "version" to version,
            "loader" to loader.displayName,
            "loaderId" to loader.id,
            "minecraft" to ReleaseNames.minecraftLabel(releases, releases.first()),
            "mc" to releases.first(),
        )

        mpp.dryRun.set(targets.dryRun)
        mpp.file.set(spec.file)
        if (spec.sourcesFile.isPresent) mpp.additionalFiles.from(spec.sourcesFile)
        mpp.displayName.set(ReleaseNames.renderIn(spec.displayName.get(), values, "publishing { displayName }"))
        mpp.version.set(ReleaseNames.renderIn(spec.versionNumber.get(), values, "publishing { versionNumber }"))
        spec.releaseType.orNull?.let { type ->
            mpp.type.set(
                when (ReleaseTypes.parse(type)) {
                    ReleaseType.STABLE -> mpp.STABLE
                    ReleaseType.BETA -> mpp.BETA
                    ReleaseType.ALPHA -> mpp.ALPHA
                },
            )
        }
        mpp.modLoaders.add(loader.id)
        if (GithubRelease.parent(root) == null) {
            GithubRelease.registerParent(root, targets, { version }) { values.getValue("name") }
        }
        ModPublishSetup.platforms(
            mpp,
            PlatformInputs(
                loader = loader,
                minecraftVersions = releases,
                targets = targets,
                oneconfig = false,
                fabricApi = spec.fabricApi.get(),
                kotlin = publisher.pluginManager.hasPlugin(KOTLIN_JVM),
                modrinthCompose = null,
                curseforgeCompose = null,
                modrinth = spec.modrinth,
                curseforge = spec.curseforge,
                githubParent = GithubRelease.parent(root).takeIf { publisher != root },
            ),
        )
    }

    fun dryRunReasons(root: Project, lookup: (String) -> String?): List<String> = Release.targets(root, lookup).reasons

    private fun configureMaven(project: Project, spec: StandalonePublishingSpec) {
        val names = spec.mavenRepositories.get()
        val targets = PolyfrostMaven.configureRepositories(project, names, Release.flag(project, PublishTargets.DRY_RUN_PROPERTY))
        PolyfrostMaven.logDryRuns(project, targets)
    }

    fun whenEvaluated(project: Project, action: () -> Unit) {
        if (project.state.executed) action() else project.afterEvaluate { action() }
    }
}
