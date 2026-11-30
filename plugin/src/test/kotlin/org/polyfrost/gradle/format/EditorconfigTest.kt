package org.polyfrost.gradle.format

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.gradle.features.format.Editorconfig
import org.polyfrost.gradle.features.format.KtlintSettings

class EditorconfigTest {
    @TempDir
    lateinit var dir: File

    private val file get() = dir.resolve(".editorconfig")

    @Test
    fun `a missing file is stale`() {
        assertTrue(Editorconfig.isStale(file))
    }

    @Test
    fun `the synced file is fresh`() {
        Editorconfig.sync(file)
        assertFalse(Editorconfig.isStale(file))
    }

    @Test
    fun `a crlf checkout of the synced file is fresh`() {
        file.writeText(Editorconfig.render().replace("\n", "\r\n"))
        assertFalse(Editorconfig.isStale(file))
    }

    @Test
    fun `an edited file is stale`() {
        file.writeText(Editorconfig.render().replace("indent_size = 4", "indent_size = 2"))
        assertTrue(Editorconfig.isStale(file))
    }

    @Test
    fun `an extra section makes the file stale`() {
        file.writeText(Editorconfig.render() + "\n[*.json]\nindent_style = tab\n")
        assertTrue(Editorconfig.isStale(file))
    }

    @Test
    fun `sync writes lf line endings`() {
        Editorconfig.sync(file)
        assertFalse(file.readText().contains('\r'))
    }

    @Test
    fun `the rendered file carries every ktlint override`() {
        val text = Editorconfig.render()
        KtlintSettings.overrides.forEach { (key, value) -> assertTrue(text.contains("$key = $value"), key) }
        assertEquals("root = true", text.lines().first())
    }
}
