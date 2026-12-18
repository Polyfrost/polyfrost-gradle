package org.polyfrost.gradle.features

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.language.jvm.tasks.ProcessResources
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.beta.BetaBuild
import org.polyfrost.gradle.features.beta.GenerateBuildInfo
import org.polyfrost.gradle.features.publish.Release

object BetaFeature : Feature {
    override val name: String = "beta"

    override val rules: List<Rule> = listOf(
        Rule(
            BetaBuild.RULE,
            "polyfrost",
            Severity.ERROR,
            "Beta builds go to testers privately: releasePreflight and tagRelease refuse them unless the release is a dry run.",
            "Build without -P${BetaBuild.PROPERTY} and POLYFROST_${BetaBuild.ENV_SUFFIX} (or their namespaced names) to release.",
        ),
    )

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val info = project.tasks.register(BetaBuild.GENERATE_TASK, GenerateBuildInfo::class.java) {
            group = "build"
            description = "Writes ${BetaBuild.resourcePath(ctx.modId)}, which tells the mod at runtime whether it is a beta build."
            modId.set(ctx.modId)
            beta.set(ctx.isBeta)
            version.set(ctx.buildVersion)
            outputDir.set(project.layout.buildDirectory.dir("generated/polyfrost/buildInfo"))
        }
        project.afterEvaluate {
            if (ext.buildInfo.get()) project.tasks.named("processResources", ProcessResources::class.java) { from(info) }
        }
    }

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) {
        if (!BetaBuild.enabled(project)) return
        val properties = PolyProperties.of(project)
        project.logger.lifecycle(
            "This is a beta build for testers (-P${properties.key(BetaBuild.PROPERTY)} or ${properties.envName(BetaBuild.ENV_SUFFIX)}). It cannot be released.",
        )
        project.tasks.matching { it.name == Release.TAG_TASK }.configureEach {
            doFirst {
                val targets = Release.targets(project, Release.releaseLookup(project))
                if (!targets.dryRun) throw GradleException(BetaBuild.releaseProblem(Release.modVersion(project), properties).format())
            }
        }
    }
}
