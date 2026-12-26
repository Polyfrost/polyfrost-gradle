package org.polyfrost.gradle.features.api

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.Dependency
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.work.DisableCachingByDefault
import org.polyfrost.gradle.CheckTier
import org.polyfrost.gradle.ModContext
import org.polyfrost.gradle.PolyCheck
import org.polyfrost.gradle.PolyfrostExtension
import org.polyfrost.gradle.Severity
import org.polyfrost.gradle.features.lifecycle.Problem
import org.polyfrost.gradle.features.lifecycle.ProblemReports
import org.polyfrost.gradle.features.loader.LoaderPlatforms

object IntegrationSetup {
    const val CHECK_TASK = "checkIntegrations"

    fun configure(project: Project, ext: PolyfrostExtension, ctx: ModContext) {
        val resolved = project.provider {
            Integrations.resolve(
                ext.integrations.get(),
                ctx.mcVersion,
                ctx.loader.id,
                ext.integrationGroups.get(),
                ext.integrationSlugs.get(),
                { ctx.defaultGroup },
            ) { ctx.prop(it) }
        }
        val platform = LoaderPlatforms.of(ctx)
        addLater(project, platform.compileOnlyModsConfiguration) { resolved.get().map { project.dependencies.create(it.api) } }
        addLater(project, platform.localRuntimeModsConfiguration) { resolved.get().map { project.dependencies.create(it.mod) } }

        val modJson = project.tasks.named("processResources", ProcessResources::class.java)
            .map { File(it.destinationDir, "fabric.mod.json") }
        val check = project.tasks.register(CHECK_TASK, CheckIntegrationsTask::class.java) {
            group = PolyCheck.GROUP
            description = "Checks that fabric.mod.json lists required integrations under depends and keeps optional ones out of it."
            integrations.set(ext.integrations)
            this.modJson.from(modJson)
            problems.set(PolyCheck.problemsFile(project, CHECK_TASK))
            dependsOn("processResources")
        }
        project.tasks.named("check") { dependsOn(check) }
        PolyCheck.check(project, check, CheckTier.NODE)
    }

    private fun addLater(project: Project, configuration: String, dependencies: () -> List<Dependency>) {
        project.configurations.named(configuration) {
            this.dependencies.addAllLater(project.provider(dependencies))
        }
    }
}

@DisableCachingByDefault(because = "The check reads one small file.")
abstract class CheckIntegrationsTask : DefaultTask() {
    @get:Input
    abstract val integrations: MapProperty<String, Boolean>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val modJson: ConfigurableFileCollection

    @get:OutputFile
    abstract val problems: RegularFileProperty

    @TaskAction
    fun run() {
        val wanted = integrations.get()
        val found = if (wanted.isEmpty()) emptyList() else IntegrationMetadata.problems(readModJson(), wanted)
        ProblemReports.write(problems.get().asFile, found.map(::problem))
        if (found.isNotEmpty()) throw GradleException(found.joinToString("\n"))
    }

    private fun readModJson(): String = modJson.files.firstOrNull(File::isFile)?.readText(Charsets.UTF_8)
        ?: throw GradleException(
            "[polyfrost:${ApiRules.INTEGRATION_DEPENDS}] $path found no processed fabric.mod.json, so the integrations cannot be checked. " +
                "Add $MOD_JSON.",
        )

    private fun problem(message: String) = Problem(
        path = MOD_JSON,
        line = 0,
        tool = "polyfrost",
        rule = ApiRules.INTEGRATION_DEPENDS,
        severity = Severity.ERROR,
        message = message.removePrefix("[polyfrost:${ApiRules.INTEGRATION_DEPENDS}] "),
        fix = "",
    )

    private companion object {
        const val MOD_JSON = "src/main/resources/fabric.mod.json"
    }
}
