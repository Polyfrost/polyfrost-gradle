package org.polyfrost.gradle.features.publish

import me.modmuss50.mpp.ModPublishExtension
import org.gradle.api.Project
import org.polyfrost.gradle.BuildState
import org.polyfrost.gradle.ModLoader
import org.polyfrost.gradle.PlatformSpec

data class PlatformInputs(
    val loader: ModLoader,
    val minecraftVersions: List<String>,
    val targets: PublishTargets,
    val oneconfig: Boolean,
    val fabricApi: Boolean,
    val osl: Boolean,
    val kotlin: Boolean,
    val modrinthCompose: String?,
    val curseforgeCompose: String?,
    val modrinth: PlatformSpec,
    val curseforge: PlatformSpec,
)

object ModPublishSetup {
    const val PUBLISH_MODRINTH = "publishModrinth"
    const val PUBLISH_CURSEFORGE = "publishCurseforge"
    const val PUBLISH_GITHUB = GithubRelease.TASK
    private const val PLACEHOLDER_ID = "dry-run"

    fun platforms(project: Project, mpp: ModPublishExtension, inputs: PlatformInputs) {
        val targets = inputs.targets
        if (targets.modrinth.enabled) {
            val slugs = PublishDependencies.slugs(
                inputs.loader,
                inputs.oneconfig,
                inputs.fabricApi,
                inputs.osl,
                inputs.modrinthCompose,
                inputs.modrinth.requiredSlugs.get(),
                inputs.modrinth.optionalSlugs.get(),
                inputs.kotlin,
            )
            mpp.modrinth {
                projectId.set(targets.modrinth.projectId ?: PLACEHOLDER_ID)
                accessToken.set(if (targets.dryRun) "" else targets.modrinth.token.orEmpty())
                minecraftVersions.addAll(inputs.minecraftVersions)
                environment.set(CLIENT_ONLY)
                if (slugs.requires.isNotEmpty()) requires(*slugs.requires.toTypedArray())
                if (slugs.optional.isNotEmpty()) optional(*slugs.optional.toTypedArray())
            }
        }

        if (targets.curseforge.enabled && inputs.loader != ModLoader.ORNITHE) {
            val slugs = PublishDependencies.slugs(
                inputs.loader,
                inputs.oneconfig,
                inputs.fabricApi,
                inputs.osl,
                inputs.curseforgeCompose,
                inputs.curseforge.requiredSlugs.get(),
                inputs.curseforge.optionalSlugs.get(),
                inputs.kotlin,
            )
            mpp.curseforge {
                projectId.set(targets.curseforge.projectId ?: PLACEHOLDER_ID)
                accessToken.set(if (targets.dryRun) "" else targets.curseforge.token.orEmpty())
                minecraftVersions.addAll(inputs.minecraftVersions)
                client.set(true)
                if (slugs.requires.isNotEmpty()) requires(*slugs.requires.toTypedArray())
                if (slugs.optional.isNotEmpty()) optional(*slugs.optional.toTypedArray())
            }
        }

        val githubParent = BuildState.of(project).githubParent
        if (targets.github.enabled && githubParent != null && project != project.rootProject) {
            mpp.github {
                accessToken.set(if (targets.dryRun) "" else targets.github.token.orEmpty())
                GithubRelease.join(project, this, githubParent)
            }
        }
    }

    fun placeholders(project: Project, label: String) {
        listOf(PUBLISH_MODRINTH, PUBLISH_CURSEFORGE).filterNot(project.tasks.names::contains).forEach { name ->
            project.tasks.register(name) {
                group = "publishing"
                description = "Does nothing: this platform is not published for $label."
            }
        }
    }
}
