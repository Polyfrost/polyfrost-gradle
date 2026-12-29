package org.polyfrost.gradle.features.format

import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

/**
 * Writes the `.editorconfig` when it is missing or differs.
 *
 * Gradle also runs a value source to check whether it can reuse the configuration cache, so the file is right after every
 * build. The value never changes, so writing the file does not invalidate that cache.
 */
abstract class EditorconfigSync : ValueSource<Boolean, EditorconfigSync.Parameters> {
    interface Parameters : ValueSourceParameters {
        val file: RegularFileProperty
    }

    override fun obtain(): Boolean {
        val file = parameters.file.get().asFile
        if (Editorconfig.isStale(file)) Editorconfig.sync(file)
        return true
    }
}
