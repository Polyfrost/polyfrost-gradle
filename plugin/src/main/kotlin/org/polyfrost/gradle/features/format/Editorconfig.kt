package org.polyfrost.gradle.features.format

import java.io.File

object Editorconfig {
    const val FILE = ".editorconfig"

    fun render(): String = buildString {
        appendLine("root = true")
        appendLine()
        appendLine("[*]")
        appendLine("charset = utf-8")
        appendLine("indent_style = space")
        appendLine("indent_size = 4")
        appendLine("insert_final_newline = true")
        appendLine()
        appendLine("[*.md]")
        appendLine("trim_trailing_whitespace = false")
        appendLine()
        appendLine("[*.{kt,kts}]")
        KtlintSettings.overrides.forEach { (key, value) -> appendLine("$key = $value") }
    }

    fun isStale(file: File): Boolean = !file.isFile || normalize(file.readText(Charsets.UTF_8)) != render()

    fun sync(file: File) {
        file.writeText(render(), Charsets.UTF_8)
    }

    private fun normalize(text: String) = text.replace("\r\n", "\n")
}
