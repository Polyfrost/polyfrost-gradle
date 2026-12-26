package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SourceLexer

/**
 * Puts parameters and arguments on a line each, when some but not all of them are.
 *
 * Runs before the formatter, which sets the indent of the new lines. A list stays as it is when that would split a line that
 * a Stonecutter comment applies to. The values of arrays and collections, such as in `intArrayOf(...)`, can stand in rows.
 */
object ArgumentLines {
    private val escapedName = Regex("`[^`\n]*`")
    private val collection = Regex("""(?:(?:[aA]rray|[lL]ist|[sS]et|[mM]ap)Of|\b(?:List|Set|Map)\.of|\basList)(?:<[^()\n]*>)?$""")

    fun split(text: String, language: SourceLanguage): String {
        val code = mask(text, language)
        val lines = text.split('\n')
        val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
        val fixed = StonecutterIndent.Layout(text, lines, language).fixedLines().map { starts[it] until starts[it + 1] }
        val breaks = mutableListOf<Int>()
        val open = ArrayDeque<Group>()
        var pos = 0
        while (pos < code.length) {
            when (code[pos]) {
                '(', '[', '{' -> open.addLast(Group(pos))
                ')', ']', '}' -> open.removeLastOrNull()?.let { group ->
                    val new = if (code[pos] == ')') group.breaks(code, pos) else emptyList()
                    if (new.none { at -> fixed.any { at in it } }) breaks += new
                }
                ',' -> open.lastOrNull()?.let { it.commas += pos }
                ';' -> open.lastOrNull()?.statements = true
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

    private class Group(val start: Int) {
        val commas = mutableListOf<Int>()
        var statements = false

        fun breaks(code: String, end: Int): List<Int> {
            val gaps = commas.map { it + 1 }.filter { code.substring(it, end).isNotBlank() }
            if (statements || collection.containsMatchIn(code.substring(code.lastIndexOf('\n', start) + 1, start))) return emptyList()
            if (gaps.map { broken(code, it) }.distinct().size < 2) return emptyList()
            val last = (end downTo start + 1).first { !code[it - 1].isWhitespace() }
            return (listOf(start + 1) + gaps).filterNot { broken(code, it) } + listOfNotNull(end.takeUnless { broken(code, last) })
        }

        private fun broken(code: String, from: Int): Boolean =
            (from until code.length).firstOrNull { code[it] == '\n' || !code[it].isWhitespace() }?.let { code[it] == '\n' } == true
    }

    // the text without comments, and with strings and escaped names that can't be taken for code
    private fun mask(text: String, language: SourceLanguage): String {
        val lexed = SourceLexer.lex(text, language, keepStrings = false)
        val masked = StringBuilder(lexed.code)
        for (i in masked.indices) if (masked[i] == ' ' && text[i] != ' ') masked[i] = 'x'
        for (comment in lexed.comments) for (i in comment) if (masked[i] == 'x') masked[i] = ' '
        return escapedName.replace(masked) { "x".repeat(it.value.length) }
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
