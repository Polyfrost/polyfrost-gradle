package org.polyfrost.gradle.features.quality

data class WildcardImport(val line: Int, val text: String)

object WildcardImports {
    private val wildcard = Regex("""^\s*(?://+|/\*+|/\^)?\s*import\s+(?:static\s+)?[^;\s]*\.\s*\*""")

    fun find(source: String): List<WildcardImport> = source.split('\n').mapIndexedNotNull { index, line ->
        if (wildcard.containsMatchIn(line)) WildcardImport(index + 1, line.trim()) else null
    }
}
