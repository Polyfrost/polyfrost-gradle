package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SourceLexer

/**
 * Puts the items of a list in brackets on a line each, when some but not all of them are: parameters, arguments, array and
 * annotation values, and enum constants.
 *
 * Runs before the formatter, which sets the indent of the new lines. A list stays as it is when that would split a line that
 * a Stonecutter comment applies to.
 */
object ArgumentLines {
    private val enumHeader = Regex("""\benum\s+(?:class\s+)?\w+\s*(?:\([^{}]*\)\s*)?(?:(?::|implements\b)[^{}()=]*)?$""")

    fun split(text: String, language: SourceLanguage): String {
        val code = SourceLexer.mask(text, language)
        val lines = text.split('\n')
        val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
        val fixed = StonecutterIndent.Layout(text, lines, language).fixedLines().map { starts[it] until starts[it + 1] }
        val breaks = mutableListOf<Int>()
        fun add(new: List<Int>) {
            if (new.none { at -> fixed.any { at in it } }) breaks += new
        }
        val open = ArrayDeque<Group>()
        var pos = 0
        while (pos < code.length) {
            when (code[pos]) {
                '(', '[' -> open.addLast(Group(pos))
                '{' -> open.addLast(braces(code, pos, language))
                ')', ']', '}' -> open.removeLastOrNull()?.let { if (it.list) add(it.breaks(code, pos)) }
                ',' -> open.lastOrNull()?.let { it.commas += pos }
                ';' -> open.lastOrNull()?.let {
                    if (it.list && it.enum) add(it.breaks(code, pos))
                    it.list = false
                }
                '<' -> pos = typeArgumentsEnd(code, pos)
            }
            pos++
        }
        return StringBuilder(text).apply {
            for (at in breaks.sortedDescending()) {
                val start = (at downTo 1).first { text[it - 1] != ' ' }
                val end = (at until text.length).first { text[it] != ' ' }
                replace(start, end, "\n")
            }
        }.toString()
    }

    private fun braces(code: String, at: Int, language: SourceLanguage): Group {
        val enum = enumHeader.containsMatchIn(code.substring(code.lastIndexOfAny(charArrayOf(';', '{', '}'), at - 1) + 1, at))
        val array = language == SourceLanguage.JAVA && (at - 1 downTo 0).firstOrNull { !code[it].isWhitespace() }?.let { code[it] in "=](,{" } == true
        return Group(at, enum || array, enum)
    }

    private class Group(val start: Int, var list: Boolean = true, val enum: Boolean = false) {
        val commas = mutableListOf<Int>()

        fun breaks(code: String, end: Int): List<Int> {
            val gaps = commas.map { it + 1 }.filter { code.substring(it, end).isNotBlank() }
            if (gaps.map { broken(code, it) }.distinct().size < 2) return emptyList()
            val last = (end downTo start + 1).first { !code[it - 1].isWhitespace() }
            return (listOf(start + 1) + gaps).filterNot { broken(code, it) } + listOfNotNull(end.takeUnless { code[it] == ';' || broken(code, last) })
        }

        private fun broken(code: String, from: Int): Boolean =
            (from until code.length).firstOrNull { code[it] == '\n' || !code[it].isWhitespace() }?.let { code[it] == '\n' } == true
    }

    // a comma between type arguments separates no arguments
    private fun typeArgumentsEnd(code: String, at: Int): Int {
        var depth = 0
        var nested = 0
        for (pos in at until code.length) {
            val c = code[pos]
            when {
                c == '<' && code[pos + 1] !in "<=" -> depth++
                c == '>' && code[pos - 1] == '-' -> Unit
                c == '>' -> if (--depth == 0) return pos
                c in "([" -> nested++
                c in ")]" -> if (--nested < 0) return at
                c.isDigit() && !code[pos - 1].isJavaIdentifierPart() -> return at
                !c.isJavaIdentifierPart() && !c.isWhitespace() && c !in ".,?&*@:-" -> return at
            }
        }
        return at
    }

    class Step(private val language: SourceLanguage) : FormatterFunc, Serializable {
        override fun apply(input: String): String = split(input, language)
    }
}
