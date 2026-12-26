package org.polyfrost.gradle.features.quality

data class InlineStonecutterComment(val line: Int, val text: String)

/**
 * Finds the Stonecutter comments that share a line with code, also in code that is commented out for other versions.
 */
object InlineStonecutter {
    private val marker = Regex("""^(?://|/\*)[?$~]""")

    fun find(source: String, language: SourceLanguage): List<InlineStonecutterComment> {
        val text = SuppressionReasons.enableStonecutterCode(source, language)
        val code = SourceLexer.mask(text, language)
        return SourceLexer.lex(text, language).comments.mapNotNull { range ->
            val comment = text.substring(range.first, range.last + 1)
            val start = text.lastIndexOf('\n', range.first) + 1
            val end = text.indexOf('\n', range.last).let { if (it < 0) text.length else it }
            if (!marker.containsMatchIn(comment) || code.substring(start, end).isBlank()) return@mapNotNull null
            InlineStonecutterComment(text.substring(0, start).count { it == '\n' } + 1, comment.trim())
        }.distinctBy { it.line }
    }
}
