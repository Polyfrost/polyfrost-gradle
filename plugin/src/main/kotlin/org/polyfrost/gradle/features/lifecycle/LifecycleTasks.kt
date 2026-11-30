package org.polyfrost.gradle.features.lifecycle

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "It copies one small resource.")
abstract class WriteProblemMatcherTask : DefaultTask() {
    @get:OutputFile
    abstract val output: RegularFileProperty

    @get:Input
    abstract val githubActions: Property<Boolean>

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun write() {
        val file = output.get().asFile
        file.parentFile.mkdirs()
        file.writeText(resource(), Charsets.UTF_8)
        if (githubActions.get()) {
            println("::add-matcher::${file.absolutePath}")
        } else {
            logger.lifecycle("Wrote ${file.absolutePath}. In GitHub Actions this task also registers it with ::add-matcher::.")
        }
    }

    companion object {
        const val RESOURCE = "/org/polyfrost/gradle/lifecycle/problem-matcher.json"

        fun resource(): String = WriteProblemMatcherTask::class.java.getResourceAsStream(RESOURCE)
            ?.use { it.reader(Charsets.UTF_8).readText() }
            ?: error("The polyfrost-gradle jar is missing $RESOURCE. Rebuild or reinstall the plugin.")
    }
}
