package org.polyfrost.gradle.features

import java.util.concurrent.Callable
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.polyfrost.gradle.BuildState
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.KeepAChangelog
import org.polyfrost.gradle.features.publish.PublishTargets
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseProblem
import org.polyfrost.gradle.features.publish.UploadKind

object ReleaseTagFeature : Feature {
    override val name: String = "release-tag"

    override val rules: List<Rule> = listOf(
        Rule(
            Release.PUBLISH_FAILED,
            "polyfrost",
            Severity.ERROR,
            "tagRelease only tags a release after every publish task in the build succeeded.",
            "Fix the failed upload, publish again, then run tagRelease.",
        ),
    )

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) =
        register(project, ext.release.push, { Release.modVersion(project) }, Release.rootModLookup(project))

    fun register(
        project: Project,
        pushTag: Provider<Boolean>,
        modVersion: () -> String,
        lookup: (String) -> String?,
    ) {
        val dir = project.rootDir
        val service = BuildState.provider(project)
        val state = service.get()
        val scheduled = project.provider { state.uploads.toList() }
        val versionValue = project.provider { modVersion() }
        val targetReasons = project.provider { Release.targets(project, lookup).reasons }
        val forced = project.provider { Release.flag(project, PublishTargets.DRY_RUN_PROPERTY) }
        val noPush = project.provider { Release.flag(project, Release.NO_PUSH_PROPERTY) }
        val noPushKey = PolyProperties.key(project, Release.NO_PUSH_PROPERTY)
        project.tasks.register(Release.TAG_TASK) {
            group = "publishing"
            description = "Creates the annotated tag v<mod.version> with the changelog section and pushes only that tag to origin."
            dependsOn(Release.PREFLIGHT_TASK)
            mustRunAfter(Callable { state.tagAfter.toList() })
            usesService(service)
            doLast {
                val version = versionValue.get()
                val tag = Release.tagName(version)
                val uploads = scheduled.get()
                val dryUploads = uploads.filter { it.isMod && it.dryRun }.map { "${it.path} is a dry run" }
                val noUploads = uploads.none { it.isMod || it.isLive }
                val skipped = uploads.mapNotNull { it.skipped }.distinct().sorted()
                val reasons = (if (noUploads || forced.get()) targetReasons.get().ifEmpty { skipped } else emptyList()) + dryUploads
                if (reasons.isNotEmpty()) {
                    logger.lifecycle("Skipping tag $tag: this is a dry run (${reasons.joinToString("; ")}).")
                    return@doLast
                }
                val finished = service.get().finishedUploads
                // the GitHub release is made from the tag, so its uploads run after this
                val failed = uploads.filter { it.kind != UploadKind.GITHUB && it.skipped == null && it.path !in finished }
                if (failed.isNotEmpty()) {
                    throw GradleException(
                        ReleaseProblem(
                            Release.PUBLISH_FAILED,
                            "Not tagging $tag because ${failed.joinToString { it.path }} failed, was skipped or did not run.",
                            "Fix the failed upload and publish again; tagRelease runs once every upload succeeds.",
                        ).format(),
                    )
                }
                val message = ChangelogSections.render(dir, version)
                    ?: throw GradleException(
                        ReleaseProblem(
                            Release.MISSING_SECTION,
                            "${KeepAChangelog.FILE} has no \"## [$version] - \" section to use as the message of $tag.",
                            "Add the section, or run ./gradlew patchChangelog, then run tagRelease again.",
                        ).format(),
                    )
                Release.tag(dir, version, message, pushTag.get() && !noPush.get(), logger::lifecycle, noPushKey)
                // again, because the uploads have long pushed the preflight's warning off the screen
                Release.warnSkipped(this, uploads)
            }
        }
    }
}
