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
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.beta.BetaBuild
import org.polyfrost.gradle.features.loader.LoaderPlatform
import org.polyfrost.gradle.features.loader.LoaderPlatforms
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.PolyfrostMaven
import org.polyfrost.gradle.features.publish.PublishDependencies
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseNames
import org.polyfrost.gradle.features.publish.ReleaseType
import org.polyfrost.gradle.features.publish.ReleaseTypes

object PublishFeature : Feature {
    override val name: String = "publish"

    const val PUBLISH_MODS = "publishMods"
    const val PUBLISH_MODRINTH = "publishModrinth"
    const val PUBLISH_CURSEFORGE = "publishCurseforge"
    const val MAVEN_PUBLICATION = "mod"
    const val DRY_RUN_RULE = "publish.dry-run"
    private const val PLACEHOLDER_ID = "dry-run"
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
            "Uploads are a dry run when publish.modrinth or publish.curseforge is missing, a token is missing, or -P${PublishTargets.DRY_RUN_PROPERTY}=true is set.",
            "Set the project IDs in stonecutter.properties.toml and modrinth.token / curseforge.token in the user gradle.properties; an empty ID turns that platform off.",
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
        root.subprojects.flatMap { node -> node.tasks.matching(::isPublishTask).toList() }

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        project.pluginManager.apply(MppPlugin::class.java)
        val forceDryRun = Release.flag(project, PublishTargets.DRY_RUN_PROPERTY)
        val targets = Release.targets(project) { ctx.localProp(it) }
        val platform = LoaderPlatforms.of(ctx)
        val mpp = project.extensions.getByType(ModPublishExtension::class.java)
        val version = ctx.modVersion

        mpp.dryRun.set(targets.dryRun)
        mpp.file.set(platform.modJar(project).flatMap { it.archiveFile })
        val nameTokens = project.provider { releaseTokens(ctx) }
        mpp.displayName.set(ext.publishing.displayName.zip(nameTokens) { template, values -> ReleaseNames.render(template, values, "displayName") })
        mpp.version.set(ext.publishing.versionNumber.zip(nameTokens) { template, values -> ReleaseNames.render(template, values, "versionNumber") })
        mpp.changelog.set(project.provider { ChangelogSections.render(project.rootProject, version) ?: NO_CHANGELOG })
        mpp.type.set(
            when (ReleaseTypes.of(version)) {
                ReleaseType.STABLE -> mpp.STABLE
                ReleaseType.BETA -> mpp.BETA
                ReleaseType.ALPHA -> mpp.ALPHA
            },
        )
        mpp.modLoaders.add(ctx.loader.id)

        val preflight = ":${Release.PREFLIGHT_TASK}"
        project.tasks.withType(PublishModTask::class.java).configureEach {
            val task = this
            dependsOn(preflight)
            doFirst { reportDryRun(task, targets) }
        }
        project.tasks.withType(PublishToMavenRepository::class.java).configureEach { dependsOn(preflight) }
        project.tasks.named(PUBLISH_MODS) { dependsOn(preflight) }

        project.afterEvaluate {
            configurePlatforms(project, ext, ctx, mpp, targets)
            if (ext.publishing.maven.get()) configureMaven(project, ext, ctx, platform, forceDryRun)
            listOf(PUBLISH_MODRINTH, PUBLISH_CURSEFORGE).filterNot(project.tasks.names::contains).forEach { name ->
                project.tasks.register(name) {
                    group = "publishing"
                    description = "Does nothing: this platform is not published for ${ctx.nodeName}."
                }
            }
        }
    }

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) {
        val controller = project.extensions.getByType(StonecutterControllerExtension::class.java)
        controller.tasks {
            order(PUBLISH_MODRINTH)
            order(PUBLISH_CURSEFORGE)
        }
        registerPreflight(project, { Release.modVersion(project) }, Release.rootLookup(project))
    }

    fun registerPreflight(project: Project, modVersion: () -> String, lookup: (String) -> String?) {
        val dir = project.rootDir
        project.tasks.register(Release.PREFLIGHT_TASK) {
            group = "publishing"
            description = "Checks the git state and the changelog before any upload; only warns on a dry run."
            doLast {
                val version = modVersion()
                val targets = Release.targets(project, lookup)
                val branch = project.providers.gradleProperty(Release.BRANCH_PROPERTY).orNull
                val problems = Release.preflight(dir, version, branch) +
                    listOfNotNull(BetaBuild.releaseProblem(version).takeIf { BetaBuild.enabled(project) })
                if (targets.dryRun) {
                    logger.lifecycle("Release preflight for v$version is a dry run (${targets.reasons.joinToString("; ")}), so problems are warnings.")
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

    private fun releaseTokens(ctx: ModContext): Map<String, String> = mapOf(
        "id" to ctx.modId,
        "name" to ctx.modName,
        "version" to ctx.modVersion,
        "loader" to ctx.loader.displayName,
        "loaderId" to ctx.loader.id,
        "minecraft" to ReleaseNames.minecraftLabel(ctx.propList("mod.mc_releases"), ctx.mcVersion),
        "mc" to ctx.mcVersion,
    )

    private fun configurePlatforms(
        project: Project,
        ext: PolyfrostExtension,
        ctx: ModContext,
        mpp: ModPublishExtension,
        targets: PublishTargets,
    ) {
        val releases = ctx.propList("mod.mc_releases").ifEmpty { listOf(ctx.mcVersion) }
        val compose = project.pluginManager.hasPlugin(COMPOSE_PLUGIN)
        fun composeSlug(key: String) = if (compose) project.providers.gradleProperty(key).orNull?.trim() else null
        val oneconfig = ext.oneconfigEnabled.get()
        val fabricApi = ext.fabricApi.get()
        val kotlin = project.pluginManager.hasPlugin(KOTLIN_JVM)

        if (targets.modrinth.enabled) {
            val slugs = PublishDependencies.modrinth(
                ctx.loader,
                oneconfig,
                fabricApi,
                composeSlug(MODRINTH_COMPOSE),
                ext.publishing.modrinth.requiredSlugs.get(),
                ext.publishing.modrinth.optionalSlugs.get(),
                kotlin,
            )
            mpp.modrinth {
                projectId.set(targets.modrinth.projectId ?: PLACEHOLDER_ID)
                accessToken.set(if (targets.dryRun) "" else targets.modrinth.token.orEmpty())
                minecraftVersions.addAll(releases)
                if (slugs.requires.isNotEmpty()) requires(*slugs.requires.toTypedArray())
                if (slugs.optional.isNotEmpty()) optional(*slugs.optional.toTypedArray())
            }
        }

        if (targets.curseforge.enabled && !ctx.isOrnithe) {
            val slugs = PublishDependencies.curseforge(
                ctx.loader,
                oneconfig,
                fabricApi,
                composeSlug(CURSEFORGE_COMPOSE),
                ext.publishing.curseforge.requiredSlugs.get(),
                ext.publishing.curseforge.optionalSlugs.get(),
                kotlin,
            )
            mpp.curseforge {
                projectId.set(targets.curseforge.projectId ?: PLACEHOLDER_ID)
                accessToken.set(if (targets.dryRun) "" else targets.curseforge.token.orEmpty())
                minecraftVersions.addAll(releases)
                client.set(true)
                if (slugs.requires.isNotEmpty()) requires(*slugs.requires.toTypedArray())
                if (slugs.optional.isNotEmpty()) optional(*slugs.optional.toTypedArray())
            }
        }
    }

    private fun configureMaven(project: Project, ext: PolyfrostExtension, ctx: ModContext, platform: LoaderPlatform, forceDryRun: Boolean) {
        project.pluginManager.apply(MavenPublishPlugin::class.java)
        val target = PolyfrostMaven.target(project, forceDryRun)
        PolyfrostMaven.repository(project, target)
        val tokens = releaseTokens(ctx) + ("version" to ctx.buildVersion)
        val spec = ext.publishing
        project.extensions.getByType(PublishingExtension::class.java).publications.register(
            MAVEN_PUBLICATION,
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
        project.tasks.withType(PublishToMavenRepository::class.java).configureEach {
            if (target.dryRun) {
                doFirst {
                    logger.lifecycle("Maven dry run (${target.reason}): ${path} publishes to ${target.url} instead of ${PolyfrostMaven.RELEASES}.")
                }
            }
        }
    }

    fun reportDryRun(task: PublishModTask, targets: PublishTargets) = reportDryRun(task, targets.reasons)

    fun reportDryRun(task: PublishModTask, reasons: List<String>) {
        if (!task.dryRun.get()) return
        val changelog = task.platform.changelog.get()
        task.logger.lifecycle(
            "Dry run (${reasons.joinToString("; ")}): ${task.path} would upload ${task.platform.displayName.get()} " +
                "with this changelog:\n----\n$changelog\n----",
        )
        val out = task.project.layout.buildDirectory.file("publishMods/${task.name}-changelog.md").get().asFile
        out.parentFile.mkdirs()
        out.writeText(changelog + "\n", Charsets.UTF_8)
    }
}
