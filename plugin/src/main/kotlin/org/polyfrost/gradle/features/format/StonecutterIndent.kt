package org.polyfrost.gradle.features.format

import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage
import org.polyfrost.gradle.features.quality.SourceLexer

/**
 * Moves the comments of each closed Stonecutter condition back to the indent of the code they wrap.
 *
 * Formatters place a comment by the code before it, so a branch that opens a method header pushes the
 * branches after it into the method body. Every marker of one condition, and the disabled code and
 * comments that directly follow a marker ending in `{`, gets the indent of the first enabled code line
 * in the condition. When no branch is enabled, it gets the indent the formatter gave the opening marker, or the
 * indent of the next code line (or of the disabled code before it, if no code follows) when the marker directly
 * follows other disabled code, since formatters line it up with that code's closing comment instead.
 */
object StonecutterIndent {
    fun align(text: String, language: SourceLanguage): String {
        val lines = text.split('\n').toMutableList()
        val layout = Layout(text, lines, language)
        val open = ArrayDeque<Chain>()
        var lineScoped: Chain? = null
        var afterBrace = false
        // a line scoped marker such as `//? if x` takes the indent of the line it scopes, resolved once chains are done
        val scopes = mutableListOf<Pair<Int, Int>>()
        var scopedMarker: Int? = null
        for (i in lines.indices) {
            if (lines[i].isBlank()) continue
            scopedMarker?.let { scopes += it to i }
            scopedMarker = null
            val scoped = lineScoped
            lineScoped = null
            val marker = layout.marker(i)
            when {
                marker != null -> {
                    scoped?.let { finish(it, lines) }
                    afterBrace = false
                    val rest = marker.substring(3).trim()
                    if (rest.startsWith("}")) {
                        val chain = open.removeLastOrNull() ?: continue
                        chain.markers += i
                        val tail = rest.substring(1).trim()
                        when {
                            tail.endsWith("{") -> {
                                open.addLast(chain)
                                afterBrace = true
                            }
                            // `//?} else` scopes only the next line, which still belongs to this chain
                            tail.isNotEmpty() -> lineScoped = chain
                            else -> finish(chain, lines)
                        }
                    } else if (rest.endsWith("{")) {
                        // formatters line up a comment with the `//?}` that ends disabled code on the line before, where
                        // they would otherwise give it the indent of the code that follows
                        val closer = (i - 1 downTo 0).firstOrNull { lines[it].isNotBlank() }?.takeIf { lines[it].trimStart().startsWith("*/") }
                        open.addLast(Chain(i).apply { if (closer != null) fallback = nextCodeIndent(i, lines, layout) ?: indent(lines[closer]) })
                        afterBrace = true
                    } else {
                        scopedMarker = i
                    }
                }
                layout.continues(i) -> Unit
                layout.startsComment(i) -> {
                    val owner = scoped ?: open.lastOrNull()?.takeIf { afterBrace }
                    owner?.blocks?.add(i..layout.commentEnd(i))
                    scoped?.let { finish(it, lines) }
                }
                else -> {
                    val indent = indent(lines[i])
                    (open + listOfNotNull(scoped)).forEach { if (it.active == null) it.active = indent }
                    scoped?.let { finish(it, lines) }
                    afterBrace = false
                }
            }
        }
        lineScoped?.let { finish(it, lines) }
        for ((marker, target) in scopes.asReversed()) lines[marker] = " ".repeat(indent(lines[target])) + lines[marker].trimStart()
        return lines.joinToString("\n")
    }

    private fun finish(chain: Chain, lines: MutableList<String>) {
        val target = chain.active ?: chain.fallback ?: indent(lines[chain.markers.first()])
        for (block in chain.blocks) {
            val first = indent(lines[block.first])
            if (first == target) continue
            // a body left of the first line means only the first line was moved, as IntelliJ does
            val whole = (block.first + 1 until block.last).all { lines[it].isBlank() || indent(lines[it]) >= first }
            for (j in if (whole) block else block.first..block.first) lines[j] = shift(lines[j], target - first)
        }
        for (m in chain.markers) lines[m] = " ".repeat(target) + lines[m].trimStart()
    }

    private fun nextCodeIndent(from: Int, lines: List<String>, layout: Layout): Int? {
        var j = from + 1
        while (j < lines.size) {
            when {
                lines[j].isBlank() || layout.marker(j) != null || layout.continues(j) -> j++
                layout.startsComment(j) -> j = layout.commentEnd(j) + 1
                else -> return indent(lines[j]) + if (lines[j].trimStart().startsWith("}")) INDENT else 0
            }
        }
        return null
    }

    private fun shift(line: String, delta: Int): String = when {
        line.isBlank() -> line
        delta > 0 -> " ".repeat(delta) + line
        else -> line.substring(minOf(-delta, indent(line)))
    }

    private fun indent(line: String): Int = line.length - line.trimStart().length

    private class Chain(opener: Int) {
        val markers = mutableListOf(opener)
        val blocks = mutableListOf<IntRange>()
        var active: Int? = null
        var fallback: Int? = null
    }

    private const val MARKERS = "?$~"
    private const val INDENT = 4
    private val inlineMarker = Regex("""//[?$~]|/\*[?$~]""")

    internal class Layout(private val text: String, private val lines: List<String>, language: SourceLanguage) {
        private val starts = IntArray(lines.size)
        private val inComment = BooleanArray(lines.size)
        private val comments: Map<Int, IntRange>

        init {
            for (i in 1 until lines.size) starts[i] = starts[i - 1] + lines[i - 1].length + 1
            comments = SourceLexer.lex(text, language).comments.associateBy { it.first }
            for (range in comments.values) for (i in lineOf(range.first) + 1..lineOf(range.last)) inComment[i] = true
        }

        fun continues(i: Int): Boolean = inComment[i]

        fun startsComment(i: Int): Boolean = !inComment[i] && firstColumn(i) in comments

        fun commentEnd(i: Int): Int = lineOf(comments.getValue(firstColumn(i)).last)

        // the Stonecutter comment that starts line i, also right after the end of disabled code
        fun marker(i: Int): String? {
            val closes = inComment[i] && text.startsWith("*/", firstColumn(i))
            if (inComment[i] && !closes) return null
            val at = firstColumn(i) + if (closes) 2 else 0
            if (at !in comments || !text.startsWith("//", at) || at + 2 >= text.length || text[at + 2] !in MARKERS) return null
            return text.substring(at, starts[i] + lines[i].length)
        }

        // lines that a condition or replacement on the line before or in the line itself applies to
        fun fixedLines(): Set<Int> {
            val fixed = mutableSetOf<Int>()
            var scoped = false
            for (i in lines.indices) {
                if (lines[i].isBlank()) continue
                val marker = marker(i)?.substring(3)?.trim()
                if (scoped || marker == null && !continues(i) && inlineMarker.containsMatchIn(lines[i])) fixed += i
                scoped = marker != null && !marker.endsWith("{") && marker != "}"
            }
            return fixed
        }

        private fun firstColumn(i: Int): Int = starts[i] + indent(lines[i])

        private fun lineOf(offset: Int): Int = starts.binarySearch(offset).let { if (it >= 0) it else -it - 2 }
    }

    class Step(private val language: SourceLanguage) : FormatterFunc, Serializable {
        override fun apply(input: String): String = align(input, language)
    }
}
