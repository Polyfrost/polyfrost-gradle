package org.polyfrost.gradle.features.quality

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class DetektConfigTask : DefaultTask() {
    @get:Input
    abstract val content: Property<String>

    init {
        content.convention(text())
    }

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(content.get(), Charsets.UTF_8)
        }
    }

    companion object {
        const val RESOURCE = "${QualityRules.RESOURCES}/detekt.yml"
        const val OTHER_NODES_RESOURCE = "${QualityRules.RESOURCES}/detekt-other-nodes.yml"

        fun text(resource: String = RESOURCE): String = DetektConfigTask::class.java.getResourceAsStream(resource)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("The polyfrost-gradle jar is missing $resource. Rebuild or reinstall the plugin.")
    }
}
