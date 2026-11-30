package org.polyfrost.gradle.features.test

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

@CacheableTask
abstract class GenerateTestSources : DefaultTask() {
    @get:Input
    abstract val loader: Property<String>

    @get:Input
    abstract val minecraftVersion: Property<String>

    @get:Input
    abstract val mixinTest: Property<Boolean>

    @get:OutputDirectory
    abstract val javaDir: DirectoryProperty

    @get:OutputDirectory
    abstract val resourcesDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val java = GeneratedFiles.reset(javaDir.get().asFile)
        val resources = GeneratedFiles.reset(resourcesDir.get().asFile)
        if (!mixinTest.get()) return
        val platform = TestPlatform.of(loader.get(), minecraftVersion.get())
            ?: throw GradleException(TestPlatform.unsupportedTests(loader.get(), minecraftVersion.get()))
        GeneratedFiles.write(java, TestSources.testJava(platform))
        GeneratedFiles.write(resources, TestSources.testResources(platform))
    }
}

@CacheableTask
abstract class GenerateSmokeMod : DefaultTask() {
    @get:Input
    abstract val forge: Property<Boolean>

    @get:OutputDirectory
    abstract val javaDir: DirectoryProperty

    @get:OutputDirectory
    abstract val resourcesDir: DirectoryProperty

    init {
        forge.convention(false)
    }

    @TaskAction
    fun generate() {
        GeneratedFiles.write(GeneratedFiles.reset(javaDir.get().asFile), TestSources.smokeJava(forge.get()))
        GeneratedFiles.write(GeneratedFiles.reset(resourcesDir.get().asFile), TestSources.smokeResources(forge.get()))
    }
}

object GeneratedFiles {
    fun reset(dir: File): File {
        dir.deleteRecursively()
        dir.mkdirs()
        return dir
    }

    fun write(dir: File, files: Map<String, String>) {
        files.forEach { (path, text) ->
            val file = dir.resolve(path)
            file.parentFile.mkdirs()
            file.writeText(text, Charsets.UTF_8)
        }
    }
}
