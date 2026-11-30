package org.polyfrost.gradle.features.quality

import java.io.File

enum class SourceLanguage {
    JAVA,
    KOTLIN,
    ;

    companion object {
        fun of(file: File): SourceLanguage? = when (file.extension) {
            "java" -> JAVA
            "kt" -> KOTLIN
            else -> null
        }
    }
}

data class ImportUsage(val line: Int, val text: String, val name: String, val unused: Boolean)

object UnusedImports {
    private const val NAME = """(?:`[^`\n]+`|[\p{L}_$][\p{L}\p{N}_$]*)"""
    private const val PATH = """$NAME(?:[ \t]*\.[ \t]*$NAME)*"""

    private val javaImport = Regex(
        """^[ \t]*import\s+(static\s+)?($PATH)(\s*\.\s*\*)?\s*;""",
        RegexOption.MULTILINE,
    )
    private val kotlinImport = Regex(
        """^[ \t]*import[ \t]+($PATH)([ \t]*\.[ \t]*\*)?(?:[ \t]+as[ \t]+($NAME))?[ \t]*;?""",
        RegexOption.MULTILINE,
    )
    private val packageLine = Regex("""^[ \t]*package\s+[^\n;]*;?""", RegexOption.MULTILINE)
    private val backticked = Regex("""`([^`\n]+)`""")

    private val kotlinConventions = setOf(
        "getValue", "setValue", "provideDelegate", "invoke",
        "plus", "minus", "times", "div", "rem", "mod", "rangeTo", "rangeUntil",
        "unaryPlus", "unaryMinus", "not", "inc", "dec",
        "plusAssign", "minusAssign", "timesAssign", "divAssign", "remAssign", "modAssign",
        "get", "set", "contains", "compareTo", "equals", "iterator", "next", "hasNext",
    )
    private val componentN = Regex("""component\d+""")

    private class Declared(val range: IntRange, val name: String, val original: String)

    fun scan(source: String, language: SourceLanguage): List<ImportUsage> {
        val lexed = SourceLexer.lex(source, language)
        val code = lexed.code
        val declared = mutableListOf<Declared>()
        val removed = mutableListOf<IntRange>()
        packageLine.findAll(code).forEach { removed += it.range }

        val pattern = if (language == SourceLanguage.JAVA) javaImport else kotlinImport
        for (match in pattern.findAll(code)) {
            removed += match.range
            val wildcard = match.groupValues[if (language == SourceLanguage.JAVA) 3 else 2].isNotEmpty()
            if (wildcard) continue
            val path = match.groupValues[if (language == SourceLanguage.JAVA) 2 else 1]
            val original = unquote(path.substringAfterLast('.').trim())
            val alias = if (language == SourceLanguage.KOTLIN) match.groupValues[3] else ""
            declared += Declared(match.range, if (alias.isEmpty()) original else unquote(alias), original)
        }

        val blanked = StringBuilder(code)
        for (range in removed) {
            for (i in range) if (blanked[i] != '\n' && blanked[i] != '\r') blanked.setCharAt(i, ' ')
        }
        val body = blanked.toString()
        val used = HashSet<String>()
        backticked.findAll(body).forEach { used += it.groupValues[1] }
        SourceLexer.identifiers(body, language).forEach { used += it }
        used += lexed.docReferences

        return declared.map { import ->
            val keyword = code.indexOf("import", import.range.first)
            val line = lineOf(code, keyword)
            val unused = import.name !in used && !(language == SourceLanguage.KOTLIN && isConvention(import))
            ImportUsage(line, code.substring(keyword, import.range.last + 1).trim(), import.name, unused)
        }
    }

    private fun isConvention(import: Declared): Boolean =
        listOf(import.name, import.original).any { it in kotlinConventions || componentN.matches(it) }

    private fun unquote(name: String): String = name.removePrefix("`").removeSuffix("`")

    private fun lineOf(text: String, offset: Int): Int {
        var line = 1
        for (i in 0 until offset) if (text[i] == '\n') line++
        return line
    }
}
