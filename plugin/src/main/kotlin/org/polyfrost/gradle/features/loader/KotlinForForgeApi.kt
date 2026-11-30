package org.polyfrost.gradle.features.loader

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.polyfrost.gradle.ModContext

object KotlinForForgeApi {
    const val KOTLIN_KEY = "deps.kotlinforforge_kotlin"

    private val stdlib = Regex(
        """<dependency>\s*<groupId>org\.jetbrains\.kotlin</groupId>\s*<artifactId>kotlin-stdlib</artifactId>\s*<version>([^<]+)</version>""",
    )
    private val minor = Regex("""^(\d+)\.(\d+)""")

    fun stdlibVersion(pom: String): String? = stdlib.find(pom)?.groupValues?.get(1)?.trim()

    fun apiVersion(bundled: String, compiler: String): String? {
        val (bundledMajor, bundledMinor) = parse(bundled) ?: return null
        val (compilerMajor, compilerMinor) = parse(compiler) ?: return null
        val older = bundledMajor < compilerMajor || (bundledMajor == compilerMajor && bundledMinor < compilerMinor)
        return if (older) "$bundledMajor.$bundledMinor" else null
    }

    fun configure(project: Project, ctx: ModContext, module: String, version: String) {
        val bundled = lazy { ctx.prop(KOTLIN_KEY) ?: pomStdlib(project, "$module:$version") }
        val api = project.provider {
            val kotlin = bundled.value ?: return@provider null
            apiVersion(kotlin, project.getKotlinPluginVersion())?.let(KotlinVersion::fromVersion)
        }
        project.tasks.withType(KotlinCompile::class.java).configureEach {
            compilerOptions.apiVersion.set(api)
        }
    }

    private fun pomStdlib(project: Project, coordinates: String): String? {
        val pom = project.configurations.detachedConfiguration(project.dependencies.create("$coordinates@pom"))
            .apply { isTransitive = false }
            .resolve()
            .singleOrNull()
            ?: return null
        return stdlibVersion(pom.readText(Charsets.UTF_8))
    }

    private fun parse(version: String): Pair<Int, Int>? =
        minor.find(version)?.destructured?.let { (major, minor) -> major.toInt() to minor.toInt() }
}
