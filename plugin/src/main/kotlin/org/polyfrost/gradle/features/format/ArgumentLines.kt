package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SourceLexer

/**
 * Puts the items of a list in brackets on a line each, when some but not all of them are: parameters, arguments, array and
 * annotation values, and enum constants. A list whose closing bracket is on a line of its own also gets a trailing comma where
 * the language allows one, unless a `;` ends the enum constants.
 *
 * Runs before the formatter, which sets the indent of the new lines. A list stays as it is when that would split a line that
 * a Stonecutter comment applies to. It gets no trailing comma when a Stonecutter condition follows the last item, since the
 * code for other versions can start with the comma.
 */
object ArgumentLines {
    // stops at the next declaration, as an enum class without a body has no brace of its own
    private const val HEADER = """(?:(?!\n\s*(?:\w+\s+)*(?:class|interface|object|fun)\s)[^{}])*"""
    private val enumHeader = Regex("""\benum\s+(?:class\s+)?\w+\s*(?:\($HEADER\)\s*)?(?:(?::|implements\b)$HEADER)?$""")
    private val conditionStart = Regex("""(?://|/\*)[?$~](?!\s*\})""")
    private val callee = Regex("""(?:([\w$]+)|(?<!-)>)$""")
    private val keywords = setOf("if", "when", "while", "for", "catch", "return", "throw", "in", "is", "as", "else", "do", "try")

    fun split(text: String, language: SourceLanguage): String {
        val code = SourceLexer.mask(text, language)
        val lines = text.split('\n')
        val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
        val fixed = StonecutterIndent.Layout(text, lines, language).fixedLines().map { starts[it] until starts[it + 1] }
        val edits = mutableListOf<Pair<Int, Char>>()
        fun add(group: Group, end: Int) {
            val breaks = group.breaks(code, end).takeIf { new -> new.none { at -> fixed.any { at in it } } }.orEmpty()
            edits += breaks.map { it to '\n' }
            val last = group.last(code, end)
            val empty = code.substring(group.start, last).trimEnd { it == ';' || it.isWhitespace() }.last() in ",([{"
            if (empty || code[end] == ';' || !group.trailingComma) return
            if (end !in breaks && '\n' !in code.substring(last, end)) return
            if (!conditionStart.containsMatchIn(text.substring(last, end))) edits += last to ','
        }
        val open = ArrayDeque<Group>()
        var pos = 0
        while (pos < code.length) {
            when (code[pos]) {
                '(', '[' -> open.addLast(Group(pos, trailingComma = language == SourceLanguage.KOTLIN && takesItems(code, pos)))
                '{' -> open.addLast(braces(code, pos, language, open.lastOrNull()))
                ')', ']', '}' -> open.removeLastOrNull()?.let { if (it.list) add(it, pos) }
                ',' -> open.lastOrNull()?.let {
                    it.commas += pos
                    if (language == SourceLanguage.KOTLIN) it.trailingComma = true
                }
                ';' -> open.lastOrNull()?.takeUnless { it.enum && language == SourceLanguage.KOTLIN && nextIs('}', code, pos + 1) }?.let {
                    if (it.list && it.enum) add(it, pos)
                    it.list = false
                }
                '<' -> pos = typeArgumentsEnd(code, pos)
            }
            pos++
        }
        return StringBuilder(text).apply {
            for ((at, char) in edits.sortedByDescending { it.first }) {
                if (char == ',') {
                    // ktlint would remove a `;` that ends the constants when nothing follows them
                    if (text[at - 1] == ';') setCharAt(at - 1, char) else insert(at, char)
                    continue
                }
                val start = (at downTo 1).first { text[it - 1] != ' ' }
                val end = (at until text.length).first { text[it] != ' ' }
                replace(start, end, "\n")
            }
        }.toString()
    }

    private fun nextIs(char: Char, code: String, from: Int): Boolean =
        (from until code.length).firstOrNull { !code[it].isWhitespace() }?.let { code[it] == char } == true

    // whether the bracket belongs to a call, a declaration, or a collection, and doesn't just group an expression
    private fun takesItems(code: String, at: Int): Boolean {
        val before = code.substring(code.lastIndexOf('\n', at) + 1, at)
        if (code[at] == '[') return !before.endsWith('@') && !before.endsWith(':')
        return callee.find(before)?.let { it.groupValues[1] !in keywords } == true
    }

    private fun braces(code: String, at: Int, language: SourceLanguage, outer: Group?): Group {
        val enum = enumHeader.containsMatchIn(code.substring(code.lastIndexOfAny(charArrayOf(';', '{', '}'), at - 1) + 1, at))
        val array = language == SourceLanguage.JAVA && when ((at - 1 downTo 0).firstOrNull { !code[it].isWhitespace() }?.let(code::get)) {
            '=', ']', '(', ',' -> true
            '{' -> outer?.array == true
            else -> false
        }
        return Group(at, enum || array, enum, array, trailingComma = true)
    }

    private class Group(
        val start: Int,
        var list: Boolean = true,
        val enum: Boolean = false,
        val array: Boolean = false,
        var trailingComma: Boolean,
    ) {
        val commas = mutableListOf<Int>()

        fun breaks(code: String, end: Int): List<Int> {
            val gaps = commas.map { it + 1 }.filter { code.substring(it, end).isNotBlank() }
            if (gaps.map { broken(code, it) }.distinct().size < 2) return emptyList()
            val last = last(code, end)
            return (listOf(start + 1) + gaps).filterNot { broken(code, it) } + listOfNotNull(end.takeUnless { code[it] == ';' || broken(code, last) })
        }

        // the end of the last item
        fun last(code: String, end: Int): Int = (end downTo start + 1).first { !code[it - 1].isWhitespace() }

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
