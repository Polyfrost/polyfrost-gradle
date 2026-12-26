package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage

/**
 * Removes the blank lines at the start and end of each Stonecutter condition.
 *
 * ktlint demands some of them, so this runs before it, where they would hide other blank lines it demands, and after it.
 */
object ConditionEdges {
    fun trim(text: String, language: SourceLanguage): String {
        val lines = text.split('\n')
        val layout = StonecutterIndent.Layout(text, lines, language)
        fun marker(range: IntProgression) = range.firstOrNull { lines[it].isNotBlank() }?.let(layout::marker)?.substring(3)?.trim()
        return lines.filterIndexed { i, line ->
            if (line.isNotBlank()) return@filterIndexed true
            val before = marker(i - 1 downTo 0)
            (before == null || before == "}") && marker(i + 1 until lines.size)?.startsWith("}") != true
        }.joinToString("\n")
    }

    class Step(private val language: SourceLanguage) : FormatterFunc, Serializable {
        override fun apply(input: String): String = trim(input, language)
    }
}
