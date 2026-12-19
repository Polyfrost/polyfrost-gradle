package org.polyfrost.gradle.features

import dev.kikugie.stonecutter.controller.StonecutterControllerExtension
import me.modmuss50.mpp.ModPublishExtension
import me.modmuss50.mpp.MppPlugin
import me.modmuss50.mpp.PublishModTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.plugins.MavenPublishPlugin
import org.gradle.api.publish.maven.tasks.PublishToMavenRepository
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.beta.BetaBuild
import org.polyfrost.gradle.features.loader.LoaderPlatform
import org.polyfrost.gradle.features.loader.LoaderPlatforms
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.GithubRelease
import org.polyfrost.gradle.features.publish.ModPublishSetup
import org.polyfrost.gradle.features.publish.PlatformInputs
import org.polyfrost.gradle.features.publish.PolyfrostMaven
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseProblem
import org.polyfrost.gradle.features.publish.ReleaseNames
import org.polyfrost.gradle.features.publish.ReleaseType
import org.polyfrost.gradle.features.publish.ReleaseTypes
import org.polyfrost.gradle.rootBuildDirectory
import java.io.File
import java.net.URI

object PublishFeature : Feature {
    override val name: String = "publish"

    const val PUBLISH_MODS = "publishMods"
    const val PUBLISH_MODRINTH = ModPublishSetup.PUBLISH_MODRINTH
    const val PUBLISH_CURSEFORGE = ModPublishSetup.PUBLISH_CURSEFORGE
    const val PUBLISH_GITHUB = ModPublishSetup.PUBLISH_GITHUB
    const val MAVEN_PUBLICATION = "mod"
    const val DRY_RUN_RULE = "publish.dry-run"
    private const val NO_CHANGELOG = "No changelog provided."
    private const val COMPOSE_PLUGIN = "org.jetbrains.kotlin.plugin.compose"
    private const val KOTLIN_JVM = "org.jetbrains.kotlin.jvm"
    private const val MODRINTH_COMPOSE = "publish.modrinth.compose-bundle"
    private const val CURSEFORGE_COMPOSE = "publish.curseforge.compose-bundle.slug"
    private const val TOOL = "polyfrost"
    private const val JAVA_COMPONENT = "java"

    val PUBLISH_TASK_NAMES: Set<String> = setOf(PUBLISH_MODS, PUBLISH_MODRINTH, PUBLISH_CURSEFORGE, "publish")

    override val rules: List<Rule> = listOf(
        Rule(
            ReleaseNames.RULE,
            TOOL,
            Severity.ERROR,
            "publishing { displayName } and { versionNumber } are templates made of {name}, {version}, {loader}, {loaderId}, {minecraft} and {mc}.",
            "Fix the misspelled token, or drop the setting to use the default \"${ReleaseNames.DEFAULT_NAME}\".",
        ),
        Rule(
            DRY_RUN_RULE,
            TOOL,
            Severity.WARNING,
            "Uploads are a dry run when publish.modrinth or publish.curseforge is missing, publish.github is missing and origin is not on GitHub, a token is missing, or -P${PublishTargets.DRY_RUN_PROPERTY}=true is set.",
            "Set the project IDs in stonecutter.properties.toml and ${PublishTargets.MODRINTH_TOKEN} / ${PublishTargets.CURSEFORGE_TOKEN} / ${PublishTargets.GITHUB_TOKEN} in the user gradle.properties; an empty ID turns that platform off.",
        ),
        Rule(
            Release.RENAMED_PROPERTY,
            TOOL,
            Severity.WARNING,
            "The upload tokens and the repo.polyfrost.org login are read only from their polyfrost.* Gradle properties.",
            "Rename modrinth.token, curseforge.token, github.token, polyfrostRepoUsername and polyfrostRepoToken to ${PublishTargets.MODRINTH_TOKEN}, ${PublishTargets.CURSEFORGE_TOKEN}, ${PublishTargets.GITHUB_TOKEN}, ${PolyfrostMaven.USERNAME} and ${PolyfrostMaven.TOKEN}.",
        ),
        Rule(
            Release.GIT,
            TOOL,
            Severity.ERROR,
            "A release must be built from a git clone with at least one commit.",
            "Release from a clone of the mod's repository.",
        ),
        Rule(
            Release.DIRTY,
            TOOL,
            Severity.ERROR,
            "releasePreflight needs a clean working tree.",
            "Commit, stash or remove local changes before publishing.",
        ),
        Rule(
            Release.NOT_ON_DEFAULT,
            TOOL,
            Severity.ERROR,
            "The release commit must already be on origin's default branch.",
            "Push or merge the commit to the default branch, git fetch origin, then publish from it.",
        ),
        Rule(
            Release.TAG_TAKEN,
            TOOL,
            Severity.ERROR,
            "The tag v<mod.version> already points at a different commit.",
            "Bump mod.version for a new release; tags are never moved.",
        ),
        Rule(
            Release.MAVEN_LOCAL,
            TOOL,
            Severity.ERROR,
            "A release that uploads for real can't send its Maven publications to the local dry-run folder.",
            "Set ${PolyfrostMaven.USERNAME} and ${PolyfrostMaven.TOKEN} in the user gradle.properties, or leave the Maven publish tasks out of the release build.",
        ),
        Rule(
            Release.MISSING_SECTION,
            TOOL,
            Severity.ERROR,
            "CHANGELOG.md needs a dated, non-empty \"## [<mod.version>] - YYYY-MM-DD\" section before publishing.",
            "Write the section, or run ./gradlew patchChangelog to turn [Unreleased] into it.",
        ),
    )

    fun isPublishTask(task: Task): Boolean =
        task.name in PUBLISH_TASK_NAMES || task is PublishModTask || task is PublishToMavenRepository

    fun publishTasks(root: Project): List<Task> =
        root.allprojects.flatMap { node -> node.tasks.matching(::isPublishTask).toList() }

    fun isTagGated(task: Task): Boolean = isPublishTask(task) && task.name != PUBLISH_MODS && !GithubRelease.isUpload(task)

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        project.pluginManager.apply(MppPlugin::class.java)
        val forceDryRun = Release.flag(project, PublishTargets.DRY_RUN_PROPERTY)
        val targets = Release.targets(project) { ctx.localProp(it) }
        val platform = LoaderPlatforms.of(ctx)
        val mpp = project.extensions.getByType(ModPublishExtension::class.java)
        val version = ctx.modVersion

        mpp.dryRun.set(targets.dryRun)
        mpp.file.set(platform.modJar(project).flatMap { it.archiveFile })
        mpp.additionalFiles.from(platform.modSourcesJar(project).flatMap { it.archiveFile })
        val nameTokens = project.provider { ReleaseNames.values(ctx) }
        mpp.displayName.set(ext.publishing.displayName.zip(nameTokens) { template, values -> ReleaseNames.render(template, values, "displayName") })
        mpp.version.set(ext.publishing.versionNumber.zip(nameTokens) { template, values -> ReleaseNames.render(template, values, "versionNumber") })
        val rawChangelog = ext.publishing.rawChangelog
        mpp.changelog.set(
            project.provider {
                val root = project.rootProject
                (if (rawChangelog.get()) ChangelogSections.raw(root, version) else ChangelogSections.render(root, version)) ?: NO_CHANGELOG
            },
        )
        mpp.type.set(
            ext.publishing.releaseType.map(ReleaseTypes::parse).orElse(ReleaseTypes.of(version)).map {
                when (it) {
                    ReleaseType.STABLE -> mpp.STABLE
                    ReleaseType.BETA -> mpp.BETA
                    ReleaseType.ALPHA -> mpp.ALPHA
                }
            },
        )
        mpp.modLoaders.add(ctx.loader.id)

        val preflight = ":${Release.PREFLIGHT_TASK}"
        project.tasks.withType(PublishModTask::class.java).configureEach {
            val task = this
            val changelogOut = project.layout.buildDirectory.file("publishMods/${task.name}-changelog.md")
            dependsOn(preflight)
            doFirst { reportDryRun(task, targets.reasons, changelogOut.get().asFile) }
        }
        project.tasks.withType(PublishToMavenRepository::class.java).configureEach { dependsOn(preflight) }
        project.tasks.named(PUBLISH_MODS) { dependsOn(preflight) }

        project.afterEvaluate {
            configurePlatforms(project, ext, ctx, mpp, targets)
            if (ext.publishing.maven.get()) configureMaven(project, ext, ctx, platform, forceDryRun)
            ModPublishSetup.placeholders(project, ctx.nodeName)
        }
    }

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) {
        val controller = project.extensions.getByType(StonecutterControllerExtension::class.java)
        controller.tasks {
            order(PUBLISH_MODRINTH)
            order(PUBLISH_CURSEFORGE)
        }
        val lookup = Release.releaseLookup(project)
        Release.warnRenamedProperties(project)
        registerPreflight(project, { Release.modVersion(project) }, lookup)
        GithubRelease.registerParent(project, Release.targets(project, lookup), { Release.modVersion(project) }) {
            lookup("mod.name") ?: lookup("mod.id") ?: project.name
        }
        // the settings plugin gates the other projects
        gateMavenPublishing(project)
    }

    fun gateMavenPublishing(publisher: Project) {
        val preflight = ":${Release.PREFLIGHT_TASK}"
        val forcedDryRun = publisher.provider { Release.flag(publisher, PublishTargets.DRY_RUN_PROPERTY) }
        val dryRunKey = PolyProperties.key(publisher, PublishTargets.DRY_RUN_PROPERTY)
        publisher.tasks.withType(PublishToMavenRepository::class.java).configureEach {
            val task = this
            val repositoryUrl = publisher.provider { task.repository?.url?.toString() }
            dependsOn(preflight)
            doFirst {
                val url = repositoryUrl.orNull?.let(::URI)
                if (forcedDryRun.get() && url?.scheme != "file") {
                    throw GradleException(
                        "-P$dryRunKey=true is set, but ${task.path} would publish to $url. " +
                            "Point that repository at a local folder on a dry run, or drop the property to publish.",
                    )
                }
            }
        }
    }

    fun registerPreflight(project: Project, modVersion: () -> String, lookup: (String) -> String?) {
        val dir = project.rootDir
        val versionValue = project.provider { modVersion() }
        val dryRunReasons = project.provider { Release.targets(project, lookup).let { if (it.dryRun) it.reasons else null } }
        val branchValue = PolyProperties.provider(project, Release.BRANCH_PROPERTY)
        val beta = project.provider { BetaBuild.enabled(project) }
        val liveUpload = project.objects.property(Boolean::class.javaObjectType).convention(false)
        val allUploadsDry = project.objects.property(Boolean::class.javaObjectType).convention(false)
        val localMaven = project.objects.listProperty(String::class.java)
        val dryRunDir = project.rootBuildDirectory.dir(PolyfrostMaven.DRY_RUN_DIR).asFile.toPath().normalize()
        // only the namespace, so the task action does not capture the project
        val polyProperties = PolyProperties(PolyProperties.of(project).namespace, { null })
        val branchKey = PolyProperties.key(project, Release.BRANCH_PROPERTY)
        val mavenLogin = PolyProperties.of(project).let { "${it.key(PolyfrostMaven.USERNAME)} and ${it.key(PolyfrostMaven.TOKEN)}" }
        project.gradle.taskGraph.whenReady {
            // reading other projects' tasks breaks isolated projects, so builds without a release don't
            if (!hasTask(":${Release.PREFLIGHT_TASK}")) return@whenReady
            val uploads = allTasks.filterIsInstance<PublishModTask>()
            val maven = allTasks.filterIsInstance<PublishToMavenRepository>()
            val liveMaven = maven.any { it.repository?.url?.scheme?.let { s -> s != "file" } == true }
            val tagging = allTasks.any { it.project == project && it.name == Release.TAG_TASK }
            liveUpload.set(liveMaven || uploads.any { !it.dryRun.get() })
            localMaven.set(
                maven.filter { task ->
                    task.repository?.url?.takeIf { it.scheme == "file" }?.let { File(it).toPath().normalize().startsWith(dryRunDir) } == true
                }.map { it.path },
            )
            allUploadsDry.set(
                if (tagging) {
                    uploads.isNotEmpty() && uploads.all { it.dryRun.get() }
                } else {
                    !liveUpload.get() && (uploads.isNotEmpty() || maven.isNotEmpty())
                },
            )
        }
        project.tasks.register(Release.PREFLIGHT_TASK) {
            group = "publishing"
            description = "Checks the git state and the changelog before any upload; only warns on a dry run."
            doLast {
                val version = versionValue.get()
                val reasons = when {
                    liveUpload.get() -> null
                    allUploadsDry.get() -> dryRunReasons.orNull ?: listOf("every upload task in this build is a dry run")
                    else -> dryRunReasons.orNull
                }
                val strictProblems = if (reasons == null) {
                    Release.remoteTagProblems(dir, version) + localMaven.get().map { path ->
                        ReleaseProblem(
                            Release.MAVEN_LOCAL,
                            "$path publishes to the local dry-run folder because the Maven credentials are missing, but this is a live release.",
                            "Set $mavenLogin in the user gradle.properties, or leave the Maven publish tasks out of the release build.",
                        )
                    }
                } else {
                    emptyList()
                }
                val problems = Release.preflight(dir, version, branchValue.orNull, branchKey) +
                    listOfNotNull(BetaBuild.releaseProblem(version, polyProperties).takeIf { beta.get() }) + strictProblems
                if (reasons != null) {
                    logger.lifecycle("Release preflight for v$version is a dry run (${reasons.joinToString("; ")}), so problems are warnings.")
                    problems.forEach { logger.warn("warning: ${it.format()}") }
                } else if (problems.isNotEmpty()) {
                    throw GradleException(
                        "Release preflight for v$version failed:\n" + problems.joinToString("\n") { it.format() },
                    )
                } else {
                    logger.lifecycle("Release preflight for v$version passed.")
                }
            }
        }
    }

    private fun configurePlatforms(
        project: Project,
        ext: PolyfrostExtension,
        ctx: ModContext,
        mpp: ModPublishExtension,
        targets: PublishTargets,
    ) {
        val compose = project.pluginManager.hasPlugin(COMPOSE_PLUGIN)
        fun composeSlug(key: String) = if (compose) project.providers.gradleProperty(key).orNull?.trim() else null
        ModPublishSetup.platforms(
            project,
            mpp,
            PlatformInputs(
                loader = ctx.loader,
                minecraftVersions = ctx.propList("mod.mc_releases").ifEmpty { listOf(ctx.mcVersion) },
                targets = targets,
                oneconfig = ext.oneconfigEnabled.get(),
                fabricApi = ext.fabricApi.get(),
                kotlin = project.pluginManager.hasPlugin(KOTLIN_JVM),
                modrinthCompose = composeSlug(MODRINTH_COMPOSE),
                curseforgeCompose = composeSlug(CURSEFORGE_COMPOSE),
                modrinth = ext.publishing.modrinth,
                curseforge = ext.publishing.curseforge,
                githubParent = if (GithubRelease.hasModParent(project)) ({ GithubRelease.parent(project) }) else null,
            ),
        )
    }

    private fun configureMaven(project: Project, ext: PolyfrostExtension, ctx: ModContext, platform: LoaderPlatform, forceDryRun: Boolean) {
        project.pluginManager.apply(MavenPublishPlugin::class.java)
        val spec = ext.publishing
        val targets = configureMavenRepositories(project, ext, forceDryRun)
        val tokens = ReleaseNames.values(ctx, ctx.buildVersion)
        project.extensions.getByType(PublishingExtension::class.java).publications.register(
            spec.mavenPublication.get(),
            MavenPublication::class.java,
        ) {
            groupId = ctx.modGroup
            artifactId = ReleaseNames.render(spec.mavenArtifactId.get(), tokens, "mavenArtifactId")
            version = ReleaseNames.render(spec.mavenVersion.get(), tokens, "mavenVersion")
            if (spec.mavenDependencies.get()) {
                from(project.components.getByName(JAVA_COMPONENT))
            } else {
                artifact(platform.modJar(project)) { classifier = null }
                artifact(platform.modSourcesJar(project)) { classifier = "sources" }
            }
        }
        PolyfrostMaven.logDryRuns(project, targets)
    }

    fun configureMavenRepositories(project: Project, ext: PolyfrostExtension, forceDryRun: Boolean): List<Pair<String, PolyfrostMaven.Target>> =
        PolyfrostMaven.configureRepositories(project, ext.publishing.mavenRepositories.get(), forceDryRun)

    fun reportDryRun(task: PublishModTask, reasons: List<String>, out: File) {
        if (!task.dryRun.get()) return
        val changelog = task.platform.changelog.get()
        task.logger.lifecycle(
            "Dry run (${reasons.joinToString("; ")}): ${task.path} would upload ${task.platform.displayName.get()} " +
                "with this changelog:\n----\n$changelog\n----",
        )
        out.parentFile.mkdirs()
        out.writeText(changelog + "\n", Charsets.UTF_8)
    }
}
