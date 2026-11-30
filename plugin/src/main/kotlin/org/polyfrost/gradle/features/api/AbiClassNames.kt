package org.polyfrost.gradle.features.api

import java.io.File

object AbiClassNames {
    const val MATCH_EVERYTHING = "**"

    private val SKIPPED = setOf("module-info", "package-info")

    fun of(classDirs: Iterable<File>): Set<String> = classDirs
        .filter(File::isDirectory)
        .flatMap { dir ->
            dir.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".class") }
                .map { it.relativeTo(dir).invariantSeparatorsPath }
                .toList()
        }
        .mapNotNull(::fromPath)
        .toSortedSet()

    fun fromPath(path: String): String? {
        if (!path.endsWith(".class") || path.startsWith("META-INF/")) return null
        val binary = path.removeSuffix(".class")
        if (binary.substringAfterLast('/') in SKIPPED) return null
        return binary.replace('/', '.').replace('$', '.')
    }

    fun exclusions(included: Set<String>): Set<String> = if (included.isEmpty()) setOf(MATCH_EVERYTHING) else emptySet()
}
