package org.polyfrost.gradle

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import org.gradle.api.Project

/**
 * The Feather overrides every Ornithe node layers on top of Feather, giving shared 1.8.9 names their 1.21.1 Mojang names.
 *
 * Builds with their own Loom setup pass [file] to `ploceus.layeredMappings { mappings(...) }` after the Feather dependency.
 */
object FeatherOverrides {
    private const val RESOURCE = "/org/polyfrost/gradle/feather-overrides.tiny"

    /**
     * Returns the overrides as a Tiny v2 file in the Gradle user home, named by its content so a changed file gets a new name.
     */
    @JvmStatic
    fun file(project: Project): File {
        val bytes = FeatherOverrides::class.java.getResourceAsStream(RESOURCE)?.use { it.readBytes() }
            ?: error("$RESOURCE is missing from the plugin jar")
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).take(HASH_BYTES).joinToString("") { "%02x".format(it) }
        val file = project.gradle.gradleUserHomeDir.resolve("caches/polyfrost/feather-overrides-$hash.tiny")
        if (!file.isFile) {
            file.parentFile.mkdirs()
            val temp = File.createTempFile("feather-overrides", ".tiny", file.parentFile)
            temp.writeBytes(bytes)
            // nodes configure in parallel, so the file appears whole or not at all
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        return file
    }

    private const val HASH_BYTES = 8
}
