package org.polyfrost.gradle.features

import java.util.concurrent.Callable
import org.gradle.api.GradleException
import me.modmuss50.mpp.PublishModTask
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.publish.ChangelogSections
import org.polyfrost.gradle.features.publish.KeepAChangelog
import org.polyfrost.gradle.features.publish.Release
import org.polyfrost.gradle.features.publish.ReleaseProblem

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
        register(project, ext.release.push, { Release.modVersion(project) }, Release.rootLookup(project), lookupAlways = true)

    fun register(
        project: Project,
        pushTag: Provider<Boolean>,
        modVersion: () -> String,
        lookup: (String) -> String?,
        lookupAlways: Boolean,
    ) {
        val dir = project.rootDir
        val graph = project.gradle.taskGraph
        project.tasks.register(Release.TAG_TASK) {
            group = "publishing"
            description = "Creates the annotated tag v<mod.version> with the changelog section and pushes only that tag to origin."
            mustRunAfter(Release.PREFLIGHT_TASK)
            mustRunAfter(Callable { PublishFeature.publishTasks(project) })
            doLast {
                val version = modVersion()
                val tag = Release.tagName(version)
                val targets = Release.targets(project, lookup)
                val uploads = graph.allTasks.filterIsInstance<PublishModTask>()
                val dryUploads = uploads.filter { it.dryRun.get() }.map { "${it.path} is a dry run" }
                val reasons = (if (targets.dryRun && (lookupAlways || uploads.isEmpty())) targets.reasons else emptyList()) + dryUploads
                if (reasons.isNotEmpty()) {
                    logger.lifecycle("Skipping tag $tag: this is a dry run (${reasons.joinToString("; ")}).")
                    return@doLast
                }
                val failed = graph.allTasks.filter { it.project != project && PublishFeature.isPublishTask(it) && it.state.failure != null }
                if (failed.isNotEmpty()) {
                    throw GradleException(
                        ReleaseProblem(
                            Release.PUBLISH_FAILED,
                            "Not tagging $tag because ${failed.joinToString { it.path }} failed.",
                            "Fix the failed upload and publish again; tagRelease runs once every upload succeeds.",
                        ).format(),
                    )
                }
                val message = ChangelogSections.render(project, version)
                    ?: throw GradleException(
                        ReleaseProblem(
                            Release.MISSING_SECTION,
                            "${KeepAChangelog.FILE} has no \"## [$version] - \" section to use as the message of $tag.",
                            "Add the section, or run ./gradlew patchChangelog, then run tagRelease again.",
                        ).format(),
                    )
                val push = pushTag.get() && !Release.flag(project, Release.NO_PUSH_PROPERTY)
                Release.tag(dir, version, message, push, logger::lifecycle)
            }
        }
    }
}
