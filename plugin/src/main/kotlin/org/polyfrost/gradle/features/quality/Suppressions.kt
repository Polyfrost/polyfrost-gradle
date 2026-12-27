package org.polyfrost.gradle.features.quality

object Suppressions {
    private val annotation = Regex("""@(file:)?Suppress(?:Warnings)?\s*\(""")
    private val annotationLine = Regex("""\s*@.*""")
    private val continues = Regex("""\s*(?:\?\.|\?:|\.|=|\{|:|&&|\|\|).*""", RegexOption.DOT_MATCHES_ALL)

    /**
     * Returns the lines of [source] on which `@Suppress` or `@SuppressWarnings` turns [rule] off.
     */
    fun lines(source: String, language: SourceLanguage, rule: String): List<IntRange> {
        val code = SourceLexer.mask(source, language)
        fun line(offset: Int) = source.substring(0, minOf(offset, source.length)).count { it == '\n' } + 1
        return annotation.findAll(code).mapNotNull { match ->
            val close = close(code, match.range.last)
            if ("\"$rule\"" !in source.substring(match.range.first, close)) return@mapNotNull null
            if (match.groupValues[1].isNotEmpty()) 1..line(source.length) else line(match.range.first)..line(end(code, close, language))
        }.toList()
    }

    private fun close(code: String, open: Int): Int {
        var depth = 0
        for (i in open until code.length) {
            if (code[i] == '(') depth++
            if (code[i] == ')' && --depth == 0) return i + 1
        }
        return code.length
    }

    /**
     * Finds the end of the declaration after an annotation: its closing brace, its `;`, or in Kotlin the end of a line
     * that no other line continues.
     */
    private fun end(code: String, from: Int, language: SourceLanguage): Int {
        var depth = 0
        var lineStart = from
        for (i in from until code.length) {
            when (code[i]) {
                '(', '[', '{' -> depth++
                ')', ']' -> depth--
                '}' -> if (--depth <= 0) return i
                ';' -> if (depth == 0) return i
                '\n' -> {
                    val line = code.substring(lineStart, i)
                    val open = depth > 0 || language == SourceLanguage.JAVA || line.isBlank() || annotationLine.matches(line) ||
                        line.trimEnd().last() in "=,.:&|+-" || line.trimEnd().endsWith("->") || continues.matches(code.substring(i + 1).trimStart())
                    if (!open) return i
                    if (depth == 0) lineStart = i + 1
                }
            }
        }
        return code.length
    }
}
