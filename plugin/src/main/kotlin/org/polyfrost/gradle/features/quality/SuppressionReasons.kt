package org.polyfrost.gradle.features.quality

data class UnexplainedSuppression(val line: Int, val text: String)

object SuppressionReasons {
    private val suppression = Regex("""@(?:\w+:)?(?:java\.lang\.|kotlin\.)?Suppress(?:Warnings)?\b""")
    private val condition = Regex("""//\?[^\n]*|/\*\?.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val stonecutterComment = Regex("""^(?://|/\*)[?$~]""")
    private val whitespace = Regex("""\s+""")

    fun find(source: String, language: SourceLanguage): List<UnexplainedSuppression> {
        val text = enableStonecutterCode(source, language)
        val lexed = SourceLexer.lex(text, language)
        val lineStarts = listOf(0) + text.indices.filter { text[it] == '\n' }.map { it + 1 }
        fun lineOf(offset: Int) = lineStarts.binarySearch(offset).let { if (it >= 0) it else -it - 2 }
        val reasons = lexed.comments.filter { range -> explains(text.substring(range.first, range.last + 1)) }
        return suppression.findAll(lexed.code).mapNotNull { match ->
            val end = end(lexed.code, match.range.last + 1)
            val first = lineOf(match.range.first)
            val last = lineOf(end)
            val explained = reasons.any { range ->
                val line = lineOf(range.first)
                line in first..last || lineOf(range.last) == first - 1 && text.substring(lineStarts[line], range.first).isBlank()
            }
            if (explained) null else UnexplainedSuppression(first + 1, text.substring(match.range.first, end + 1).replace(whitespace, " "))
        }.toList()
    }

    private fun explains(comment: String): Boolean {
        if (stonecutterComment.containsMatchIn(comment) || comment.startsWith("/**") && comment != "/**/") return false
        return comment.removePrefix("//").removePrefix("/*").removeSuffix("*/").isNotBlank()
    }

    private fun end(code: String, from: Int): Int {
        var i = from
        while (i < code.length && code[i].isWhitespace()) i++
        if (i >= code.length || code[i] != '(') return from - 1
        var depth = 0
        while (i < code.length) {
            if (code[i] == '(') depth++
            if (code[i] == ')' && --depth == 0) return i
            i++
        }
        return code.length - 1
    }

    // shortcut: Java blocks nested three Stonecutter conditions deep may be cut short; split them up if one is missed
    private fun enableStonecutterCode(source: String, language: SourceLanguage): String {
        var text = source
        repeat(MAX_DEPTH) {
            val next = enableOnce(text, language)
            if (next == text) return text
            text = next
        }
        return text
    }

    private fun enableOnce(source: String, language: SourceLanguage): String {
        val out = source.toCharArray()
        var from = 0
        for (match in condition.findAll(source)) {
            if (match.range.first < from) continue
            var start = match.range.last + 1
            while (start < source.length && source[start].isWhitespace()) start++
            if (!source.startsWith("/*", start) || source.startsWith("/*?", start)) continue
            val end = blockEnd(source, start, language) ?: continue
            out[start] = ' '
            out[start + 1] = ' '
            out[end] = ' '
            out[end + 1] = ' '
            if (language == SourceLanguage.JAVA) {
                for (i in start + 2 until end - 1) {
                    if (source[i] == '/' && source[i + 1] == '^') out[i + 1] = '*'
                    if (source[i] == '^' && source[i + 1] == '/') out[i] = '*'
                }
            }
            from = end + 2
        }
        return String(out)
    }

    private fun blockEnd(source: String, start: Int, language: SourceLanguage): Int? {
        if (language == SourceLanguage.JAVA) return source.indexOf("*/", start + 2).takeIf { it >= 0 }
        var depth = 0
        var i = start
        while (i < source.length - 1) {
            when {
                source.startsWith("/*", i) -> depth++.also { i++ }
                source.startsWith("*/", i) -> if (--depth == 0) return i else i++
            }
            i++
        }
        return null
    }

    private const val MAX_DEPTH = 4
}
