package org.polyfrost.gradle.features

import dev.detekt.gradle.Detekt
import org.gradle.api.Project
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PluginInfo
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.features.lifecycle.GitHooks
import org.polyfrost.gradle.features.lifecycle.InstallGitHooksTask
import org.polyfrost.gradle.features.lifecycle.PolyfrostRulesTask
import org.polyfrost.gradle.features.lifecycle.RootRepositories
import org.polyfrost.gradle.features.lifecycle.WriteProblemMatcherTask

object CheckLifecycleFeature : Feature {
    override val name: String = "check-lifecycle"

    const val RULES = "polyfrostRules"
    const val PROBLEM_MATCHER = "writeProblemMatcher"
    const val INSTALL_HOOKS = "installGitHooks"
    const val CHANGELOG_LINT = "changelogLint"
    const val DETEKT_PLUGIN = "me.daecole.daetekt"

    override fun apply(project: Project, ext: PolyfrostExtension, ctx: ModContext) = configureDetektSarif(project)

    fun configureDetektSarif(project: Project) {
        project.pluginManager.withPlugin(DETEKT_PLUGIN) {
            project.tasks.withType(Detekt::class.java).configureEach {
                val sarif = PolyCheck.sarifFile(project, name)
                reports.sarif.required.set(true)
                reports.sarif.outputLocation.set(sarif)
                PolyCheck.reportIfScheduled(project, name, sarif)
                // detektTest and the like aren't wired to polyCheck, but the report reads their files too
                finalizedBy(":${PolyCheck.REPORT}")
            }
        }
    }

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) {
        RootRepositories.configure(project)
        val mixinLint = project.configurations.detachedConfiguration(
            project.dependencies.create("${PluginInfo.GROUP}:mixin-lint:${PluginInfo.version}"),
        ).apply { isTransitive = false }
        project.tasks.register(RULES, PolyfrostRulesTask::class.java) {
            group = PolyCheck.GROUP
            description = "Prints every rule polyfrost-gradle enforces, with why it exists and how to fix it."
            this.mixinLint.from(mixinLint)
        }
        project.tasks.register(PROBLEM_MATCHER, WriteProblemMatcherTask::class.java) {
            group = PolyCheck.GROUP
            description = "Writes a GitHub problem matcher for javac, kotlinc and Error Prone output, and registers it on GitHub Actions."
            output.set(project.layout.buildDirectory.file("${PolyCheck.REPORTS_DIR}/problem-matcher.json"))
            githubActions.set(project.providers.environmentVariable("GITHUB_ACTIONS").map { it.toBoolean() }.orElse(false))
        }
        project.tasks.register(GitHooks.TASK) {
            group = PolyCheck.GROUP
            description = "Runs the checks the git pre-commit hook needs: the changelog check and Spotless on staged Kotlin and Java files."
            dependsOn(FormatFeature.SPOTLESS_CHECK, FormatFeature.SPOTLESS_JAVA_CHECK)
            dependsOn(project.tasks.matching { it.name == CHANGELOG_LINT })
        }
        project.tasks.register(INSTALL_HOOKS, InstallGitHooksTask::class.java) {
            group = PolyCheck.GROUP
            description = "Adds ./gradlew ${GitHooks.TASK} to the git pre-commit hook, keeping any hook already there. Opt-in: run it once per clone."
            rootDir.set(project.layout.projectDirectory)
            filesKey.set(PolyProperties.key(project, FormatFeature.FILES_PROPERTY))
        }
    }
}
