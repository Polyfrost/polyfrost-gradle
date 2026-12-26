package org.polyfrost.gradle.features

import com.diffplug.gradle.spotless.SpotlessExtension
import com.diffplug.gradle.spotless.SpotlessPlugin
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.polyfrost.gradle.CheckTier
import org.polyfrost.gradle.Feature
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyProperties
import org.polyfrost.gradle.PolyfrostRootExtension
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.format.AnnotationLines
import org.polyfrost.gradle.features.format.Editorconfig
import org.polyfrost.gradle.features.format.EditorconfigCheckTask
import org.polyfrost.gradle.features.format.Gitattributes
import org.polyfrost.gradle.features.format.JavaFormat
import org.polyfrost.gradle.features.format.KtlintSettings
import org.polyfrost.gradle.features.format.StonecutterIndent
import org.polyfrost.gradle.features.format.SyncEditorconfigTask
import org.polyfrost.gradle.features.format.SyncGitattributesTask
import org.polyfrost.gradle.features.lifecycle.RootRepositories
import org.polyfrost.gradle.features.quality.SourceLanguage

object FormatFeature : Feature {
    override val name: String = "format"

    const val KOTLIN_GLOB = "src/**/*.kt"
    const val KOTLIN_SCRIPT_GLOB = "*.kts"
    const val FILES_PROPERTY = "polyfrost.format.files"
    const val SPOTLESS_CHECK = "spotlessKotlinCheck"
    const val SPOTLESS_APPLY = "spotlessKotlinApply"
    const val SPOTLESS_JAVA_CHECK = "spotlessJavaCheck"
    const val SPOTLESS_JAVA_APPLY = "spotlessJavaApply"
    const val JAVA_RULE = "format.java"
    const val SYNC_EDITORCONFIG = "syncEditorconfig"
    const val EDITORCONFIG_CHECK = "editorconfigCheck"
    const val SYNC_GITATTRIBUTES = "syncGitattributes"

    override val rules: List<Rule> = listOf(
        Rule(
            "format.ktlint",
            "spotless",
            Severity.ERROR,
            "Kotlin files in src/ do not match the ktlint ${KtlintSettings.VERSION} style that polyfrost-gradle checks. " +
                "In Stonecutter builds, import order, unused imports and every comment are left alone so Stonecutter comments survive. " +
                "Outside Stonecutter, org.polyfrost.quality also sorts imports, removes unused ones and checks the project's .kts scripts.",
            "Run ./gradlew spotlessApply (or ./gradlew polyFix) and commit the result.",
        ),
        Rule(
            JAVA_RULE,
            "spotless",
            Severity.ERROR,
            "Java files in src/ do not match the Eclipse formatter settings that polyfrost-gradle checks. In Stonecutter builds, imports, " +
                "comments and line breaks are left alone, and the line after a single-line Stonecutter condition stays one line, so Stonecutter keeps working. " +
                "Outside Stonecutter, org.polyfrost.quality also sorts imports and removes unused ones.",
            "Run ./gradlew spotlessApply (or ./gradlew polyFix) and commit the result.",
        ),
        Rule(
            EditorconfigCheckTask.STALE_RULE,
            "polyfrost",
            Severity.ERROR,
            ".editorconfig is missing or differs from the one polyfrost-gradle ships.",
            "Run ./gradlew syncEditorconfig (or ./gradlew polyFix) and commit the file.",
        ),
        Rule(
            "format.gitattributes",
            "polyfrost",
            Severity.WARNING,
            "syncGitattributes only writes .gitattributes when no tracked file would change line endings, and never replaces a custom one.",
            "If it skips, run git add --renormalize . in its own commit, then run ./gradlew syncGitattributes again.",
        ),
    )

    override fun applyRoot(project: Project, ext: PolyfrostRootExtension) {
        RootRepositories.configure(project)
        configureSpotless(project, ext)
        configureEditorconfig(project)
        configureGitattributes(project)
    }

    private fun configureSpotless(project: Project, ext: PolyfrostRootExtension) {
        project.afterEvaluate {
            val ratchet = ext.format.ratchetFrom.orNull
            if (!ratchet.isNullOrBlank()) extensions.getByType(SpotlessExtension::class.java).ratchetFrom(ratchet)
        }
        project.pluginManager.apply(SpotlessPlugin::class.java)
        val spotless = project.extensions.getByType(SpotlessExtension::class.java)
        spotless.isEnforceCheck = false
        val staged = PolyProperties.get(project, FILES_PROPERTY)
        spotless.kotlin {
            if (staged == null) {
                target(KOTLIN_GLOB)
            } else {
                target(project.files(stagedKotlinFiles(staged)))
            }
            ktlint(KtlintSettings.VERSION).editorConfigOverride(KtlintSettings.overrides)
            custom("annotationLines", AnnotationLines.Step())
            custom("stonecutterCommentIndent", StonecutterIndent.Step(SourceLanguage.KOTLIN))
        }
        JavaFormat.configure(spotless, if (staged == null) JavaFormat.GLOB else project.files(stagedFiles(staged, ".java")))
        project.tasks.named("spotlessKotlin") { mustRunAfter(SYNC_EDITORCONFIG) }
        project.tasks.named("spotlessJava") { mustRunAfter(SYNC_EDITORCONFIG) }
        wireSpotless(project, CheckTier.SOURCE)
    }

    private fun wireSpotless(project: Project, tier: CheckTier) {
        PolyCheck.check(project, project.tasks.named(SPOTLESS_CHECK), tier)
        PolyCheck.fix(project, project.tasks.named(SPOTLESS_APPLY), tier)
        PolyCheck.check(project, project.tasks.named(SPOTLESS_JAVA_CHECK), tier)
        PolyCheck.fix(project, project.tasks.named(SPOTLESS_JAVA_APPLY), tier)
    }

    fun stagedKotlinFiles(list: String): List<String> = stagedFiles(list, ".kt")

    fun stagedFiles(list: String, extension: String): List<String> = list.split(',', '\n')
        .map { it.trim().replace('\\', '/') }
        .filter { it.startsWith("src/") && it.endsWith(extension) }
        .distinct()

    fun configureProjectSpotless(project: Project, tier: CheckTier, ratchetFrom: Provider<String>, imports: Boolean) {
        project.afterEvaluate {
            val ratchet = ratchetFrom.orNull
            if (!ratchet.isNullOrBlank()) extensions.getByType(SpotlessExtension::class.java).ratchetFrom(ratchet)
        }
        project.pluginManager.apply(SpotlessPlugin::class.java)
        val spotless = project.extensions.getByType(SpotlessExtension::class.java)
        spotless.isEnforceCheck = false
        spotless.kotlin {
            if (imports) target(KOTLIN_GLOB, KOTLIN_SCRIPT_GLOB) else target(KOTLIN_GLOB)
            ktlint(KtlintSettings.VERSION).editorConfigOverride(if (imports) KtlintSettings.importOverrides else KtlintSettings.overrides)
            custom("annotationLines", AnnotationLines.Step())
            custom("stonecutterCommentIndent", StonecutterIndent.Step(SourceLanguage.KOTLIN))
        }
        JavaFormat.configure(spotless, JavaFormat.GLOB, imports)
        wireSpotless(project, tier)
    }

    fun configureEditorconfig(project: Project) {
        val file = project.layout.projectDirectory.file(Editorconfig.FILE)
        val sync = project.tasks.register(SYNC_EDITORCONFIG, SyncEditorconfigTask::class.java) {
            group = PolyCheck.GROUP
            description = "Writes the .editorconfig that polyfrost-gradle owns."
            target.set(file)
        }
        val check = project.tasks.register(EDITORCONFIG_CHECK, EditorconfigCheckTask::class.java) {
            group = PolyCheck.GROUP
            description = "Fails when .editorconfig is missing or differs from the one polyfrost-gradle ships."
            target.set(project.layout.file(project.provider { file.asFile.takeIf { it.isFile } }))
            targetPath.set(file)
            problems.set(PolyCheck.problemsFile(project, EDITORCONFIG_CHECK))
            mustRunAfter(sync)
        }
        PolyCheck.check(project, check, CheckTier.SOURCE)
        PolyCheck.fix(project, sync, CheckTier.SOURCE)
    }

    private fun configureGitattributes(project: Project) {
        val sync = project.tasks.register(SYNC_GITATTRIBUTES, SyncGitattributesTask::class.java) {
            group = PolyCheck.GROUP
            description = "Writes ${Gitattributes.FILE} when that cannot change the line endings of any tracked file."
            rootDir.set(project.layout.projectDirectory)
        }
        PolyCheck.fix(project, sync, CheckTier.SOURCE)
    }
}
