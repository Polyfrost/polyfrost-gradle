package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SourceLexer

/**
 * Puts a blank line before every annotated member of a Java class but the first, as ktlint does for Kotlin.
 *
 * The line goes above the member's comments, and never to the start or end of a Stonecutter condition.
 */
object MemberSpacing {
    private val type = Regex("""(?<![.\w$])(?:class|interface|enum|record)\s+[\w$]""")
    private val anonymous = Regex("""\bnew\s+[^;{}()=]*$""")
    private val annotationType = Regex("""@\s*interface\b""")

    fun separate(text: String): String {
        val lines = text.split('\n')
        val layout = StonecutterIndent.Layout(text, lines, SourceLanguage.JAVA)
        val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
        fun lineOf(offset: Int) = starts.binarySearch(offset).let { if (it >= 0) it else -it - 2 }
        val code = SourceLexer.mask(text, SourceLanguage.JAVA)
        val open = ArrayDeque<Boolean>()
        val blanks = mutableSetOf<Int>()
        var last = -1
        for (i in code.indices) {
            val c = code[i]
            if (c.isWhitespace()) continue
            if (c == '@' && open.lastOrNull() == true && last >= 0 && code[last] in ";}" && !annotationType.matchesAt(code, i)) {
                gap(lineOf(last) + 1..lineOf(i), lines, layout)?.let(blanks::add)
            }
            when (c) {
                '(', '[' -> open.addLast(false)
                '{' -> open.addLast(opensClass(code, last + 1))
                ')', ']', '}' -> open.removeLastOrNull()
            }
            last = i
        }
        return lines.withIndex().joinToString("\n") { (i, line) -> if (i in blanks) "\n$line" else line }
    }

    // the line to put a blank line above, or null if there is one already or no place for it
    private fun gap(range: IntRange, lines: List<String>, layout: StonecutterIndent.Layout): Int? {
        fun marker(i: Int) = layout.marker(i)?.substring(3)?.trim()
        if (range.any { lines[it].isBlank() }) return null
        return range.firstOrNull { i ->
            val before = marker(i - 1)
            !layout.continues(i) && marker(i)?.startsWith("}") != true && (before == null || before == "}")
        }
    }

    // whether the brace after the code that ends at `end` starts a class body
    private fun opensClass(code: String, end: Int): Boolean {
        val start = code.lastIndexOfAny(charArrayOf(';', '{', '}'), end - 1) + 1
        if (type.containsMatchIn(code.substring(start, end))) return true
        if (end == 0 || code[end - 1] != ')') return false
        var depth = 0
        val arguments = (end - 1 downTo 0).firstOrNull {
            if (code[it] == ')') depth++
            if (code[it] == '(') depth--
            depth == 0
        } ?: return false
        return anonymous.containsMatchIn(code.substring(maxOf(0, arguments - MAX_TYPE_LENGTH), arguments))
    }

    // enough for the type name in `new Type<...>(...)`, so a long file isn't searched for every brace
    private const val MAX_TYPE_LENGTH = 500

    class Step : FormatterFunc, Serializable {
        override fun apply(input: String): String = separate(input)
    }
}
