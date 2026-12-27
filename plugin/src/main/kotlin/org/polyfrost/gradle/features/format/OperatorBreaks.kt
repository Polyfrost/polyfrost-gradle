package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SourceLexer

/**
 * Keeps ktlint from moving an operator, a `:`, or a `{` past a Stonecutter comment, or to or from a line that one applies to,
 * since the code for other versions would then lack it or have it twice.
 *
 * ktlint only moves them when nothing but whitespace separates them from the line break, so [protect] puts a comment there that
 * [restore] removes. If one operator of a chain such as `a && b && c` has to stay, all of them do.
 */
object OperatorBreaks {
    private const val HOLD = "/*polyfrost:hold*/"
    private val hold = Regex(Regex.escape(HOLD) + " ?")
    private val leadingOperator = Regex("""&&|\|\||[*/%+-]""")
    private val leadingSign = Regex(""":(?!:)|\{""")
    private val trailingOperator = Regex("""(?:\.|\?:)$""")

    fun protect(text: String): String {
        val lines = text.split('\n')
        val layout = StonecutterIndent.Layout(text, lines, SourceLanguage.KOTLIN)
        val code = SourceLexer.mask(text, SourceLanguage.KOTLIN).split('\n')
        val fixed = layout.fixedLines()
        val held = mutableSetOf<Int>()
        // the lines of each chain by bracket depth, and whether it has to stay
        val chains = mutableMapOf<Int, MutableList<Int>>()
        val staying = mutableSetOf<Int>()
        var depth = 0
        var crossed = false
        var previous = -1
        for (i in lines.indices) {
            if (layout.marker(i) != null) crossed = true
            val line = code[i].trim()
            if (line.isEmpty()) continue
            val stays = crossed || previous in fixed
            val outer = depth - line.takeWhile { it in ")]}" }.length
            chains.keys.filter { it > outer }.forEach(chains::remove)
            if (leadingOperator.matchesAt(line, 0)) {
                val chain = chains.getOrPut(outer) {
                    staying -= outer
                    mutableListOf()
                }
                chain += i
                if (stays) staying += outer
                if (outer in staying) held += chain
            } else if (outer == depth) {
                chains -= outer
            }
            if (stays && (leadingSign.matchesAt(line, 0) || previous >= 0 && trailingOperator.containsMatchIn(code[previous].trimEnd()))) held += i
            depth += line.count { it in "([{" } - line.count { it in ")]}" }
            crossed = false
            previous = i
        }
        return lines.mapIndexed { i, line -> if (i in held) line.replaceFirst(Regex("""\S"""), "$HOLD $0") else line }.joinToString("\n")
    }

    fun restore(text: String): String = text.replace(hold, "")

    class Protect : FormatterFunc, Serializable {
        override fun apply(input: String): String = protect(input)
    }

    class Restore : FormatterFunc, Serializable {
        override fun apply(input: String): String = restore(input)
    }
}
