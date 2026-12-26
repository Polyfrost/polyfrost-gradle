package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SourceLexer

/**
 * Puts every annotation of a Kotlin declaration on a line of its own, as the Eclipse formatter does for Java.
 *
 * ktlint's own rule allows `@Foo fun bar()` and moves other code too. Annotations on parameters, types, expressions, and
 * property accessors stay where they are, and so does every line that a Stonecutter comment applies to.
 */
object AnnotationLines {
    private val modifiers = setOf(
        "public", "private", "protected", "internal", "open", "final", "abstract", "sealed", "override", "const", "lateinit",
        "inline", "noinline", "crossinline", "operator", "infix", "tailrec", "suspend", "external", "data", "inner", "value",
        "enum", "annotation", "companion", "expect", "actual",
    )
    private val declarations = setOf("fun", "val", "var", "class", "interface", "object", "typealias", "constructor")
    private val stonecutter = Regex("""//[?$~]|/\*[?$~]""")

    fun split(text: String): String {
        val lines = text.split('\n')
        val fixed = StonecutterIndent.Layout(text, lines, SourceLanguage.KOTLIN).fixedLines()
        val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
        val code = SourceLexer.lex(text, SourceLanguage.KOTLIN, keepStrings = false).code
        val breaks = mutableListOf<Pair<IntRange, String>>()
        val open = ArrayDeque<Char>()
        var line = 0
        var pos = 0
        while (pos < code.length) {
            while (starts[line + 1] <= pos) line++
            val c = code[pos]
            when (c) {
                '(', '[', '{' -> open.addLast(c)
                ')', ']', '}' -> open.removeLastOrNull()
            }
            if (c != '@' || open.lastOrNull() !in listOf(null, '{') || text.substring(starts[line], pos).isNotBlank()) {
                pos++
                continue
            }
            val gaps = mutableListOf<IntRange>()
            var end = pos
            while (end < code.length && code[end] == '@') {
                val after = annotationEnd(code, end)
                end = skipBlank(code, after)
                gaps += after until end
            }
            if (declares(code, end) && (line..lines.lineAt(starts, end)).none(fixed::contains)) {
                val indent = lines[line].takeWhile(Char::isWhitespace)
                gaps.filter { text.substring(it).let { gap -> gap.isBlank() && '\n' !in gap } }.forEach { breaks += it to "\n$indent" }
            }
            pos = end
        }
        return StringBuilder(text).apply { breaks.asReversed().forEach { (gap, new) -> replace(gap.first, gap.last + 1, new) } }.toString()
    }

    private fun List<String>.lineAt(starts: List<Int>, offset: Int): Int = indices.last { starts[it] <= offset }

    // lines that a condition or replacement on the line before or in the line itself applies to
    private fun StonecutterIndent.Layout.fixedLines(): Set<Int> {
        val fixed = mutableSetOf<Int>()
        var scoped = false
        for (i in 0 until size) {
            val text = line(i)
            if (text.isBlank()) continue
            val marker = marker(i)?.substring(3)?.trim()
            if (scoped || marker == null && !continues(i) && stonecutter.containsMatchIn(text)) fixed += i
            scoped = marker != null && !marker.endsWith("{") && marker != "}"
        }
        return fixed
    }

    private fun annotationEnd(code: String, at: Int): Int {
        var pos = at + 1
        while (pos < code.length && (code[pos].isJavaIdentifierPart() || code[pos] in ".:`")) pos++
        if (pos < code.length && code[pos] == '<') pos = closing(code, pos, '<', '>')
        if (pos < code.length && code[pos] == '[') pos = closing(code, pos, '[', ']')
        if (pos < code.length && code[pos] == '(') pos = closing(code, pos, '(', ')')
        return pos
    }

    private fun closing(code: String, at: Int, open: Char, close: Char): Int {
        var depth = 0
        for (pos in at until code.length) {
            if (code[pos] == open) depth++
            if (code[pos] == close && --depth == 0) return pos + 1
        }
        return code.length
    }

    private fun skipBlank(code: String, at: Int): Int = (at until code.length).firstOrNull { !code[it].isWhitespace() } ?: code.length

    private fun declares(code: String, at: Int): Boolean {
        var pos = at
        while (true) {
            val word = code.substring(pos).takeWhile(Char::isJavaIdentifierPart)
            if (word in declarations) return true
            if (word !in modifiers) return false
            pos = skipBlank(code, pos + word.length)
        }
    }

    class Step : FormatterFunc, Serializable {
        override fun apply(input: String): String = split(input)
    }
}
