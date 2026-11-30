package org.polyfrost.gradle.features.quality

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class DetektConfigTask : DefaultTask() {
    @get:Input
    val content: String = text()

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(content, Charsets.UTF_8)
        }
    }

    companion object {
        const val RESOURCE = "${QualityRules.RESOURCES}/detekt.yml"

        fun text(): String = DetektConfigTask::class.java.getResourceAsStream(RESOURCE)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("The polyfrost-gradle jar is missing $RESOURCE. Rebuild or reinstall the plugin.")
    }
}
