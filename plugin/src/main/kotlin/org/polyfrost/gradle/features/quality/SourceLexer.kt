package org.polyfrost.gradle.features.quality

class LexedSource(val code: String, val docReferences: Set<String>, val comments: List<IntRange>)

object SourceLexer {
    private val javaDocTag = Regex("""(?:\{@(?:link|linkplain|value)\s+|@(?:see|throws|exception)\s+)([\w$.#]+)""")
    private val kotlinDocTag = Regex("""\[([^\[\]\s]+)]|@(?:see|throws|exception|sample)\s+([\w.`]+)""")
    private val javaIdentifier = Regex("""[\p{L}_$][\p{L}\p{N}_$]*""")
    private val kotlinIdentifier = Regex("""[\p{L}_][\p{L}\p{N}_]*""")
    private val escapedName = Regex("`[^`\n]*`")

    /**
     * Blanks comments, and strings in Java. Strings in Kotlin stay by default, since a template can use an import.
     */
    fun lex(source: String, language: SourceLanguage, keepStrings: Boolean = true): LexedSource = when (language) {
        SourceLanguage.JAVA -> JavaLexer(source).run()
        SourceLanguage.KOTLIN -> KotlinLexer(source, keepStrings).run()
    }

    /**
     * Blanks comments, and writes strings and escaped names as `x`, so nothing in them can be taken for code.
     */
    fun mask(text: String, language: SourceLanguage): String {
        val lexed = lex(text, language, keepStrings = false)
        val masked = StringBuilder(lexed.code)
        for (i in masked.indices) if (masked[i] == ' ' && text[i] != ' ') masked[i] = 'x'
        for (comment in lexed.comments) for (i in comment) if (masked[i] == 'x') masked[i] = ' '
        return escapedName.replace(masked) { "x".repeat(it.value.length) }
    }

    fun identifiers(text: String, language: SourceLanguage): Sequence<String> =
        (if (language == SourceLanguage.JAVA) javaIdentifier else kotlinIdentifier).findAll(text).map { it.value }

    private fun docReferences(doc: String, language: SourceLanguage): List<String> {
        val pattern = if (language == SourceLanguage.JAVA) javaDocTag else kotlinDocTag
        return pattern.findAll(doc)
            .flatMap { match -> match.groupValues.drop(1).filter(String::isNotEmpty) }
            .flatMap { ref -> identifiers(ref.replace("`", ""), language) }
            .toList()
    }

    private abstract class Lexer(protected val source: String, private val language: SourceLanguage) {
        protected val out = StringBuilder(source.length)
        protected val docs = linkedSetOf<String>()
        private val comments = mutableListOf<IntRange>()
        protected var pos = 0

        abstract fun step()

        fun run(): LexedSource {
            while (pos < source.length) step()
            return LexedSource(out.toString(), docs, comments)
        }

        protected fun at(text: String): Boolean = source.startsWith(text, pos)

        protected fun keep(count: Int = 1) {
            out.append(source, pos, minOf(pos + count, source.length))
            pos += count
        }

        protected fun blank(count: Int = 1) {
            val end = minOf(pos + count, source.length)
            for (i in pos until end) out.append(if (source[i] == '\n' || source[i] == '\r') source[i] else ' ')
            pos = end
        }

        protected fun lineComment() {
            val start = pos
            while (pos < source.length && source[pos] != '\n') blank()
            comments += start until pos
        }

        protected fun blockComment(nested: Boolean) {
            val start = pos
            val doc = at("/**") && !at("/**/")
            blank(2)
            var depth = 1
            while (pos < source.length && depth > 0) {
                when {
                    at("*/") -> {
                        depth--
                        blank(2)
                    }
                    nested && at("/*") -> {
                        depth++
                        blank(2)
                    }
                    else -> blank()
                }
            }
            if (doc) docs.addAll(docReferences(source.substring(start, pos), language))
            comments += start until pos
        }

        protected fun quoted(quote: Char, keepContent: Boolean) {
            val emit: (Int) -> Unit = if (keepContent) ::keep else ::blank
            emit(1)
            while (pos < source.length) {
                val c = source[pos]
                when {
                    c == '\\' -> emit(2)
                    c == quote -> {
                        emit(1)
                        return
                    }
                    c == '\n' -> return
                    else -> emit(1)
                }
            }
        }
    }

    private class JavaLexer(source: String) : Lexer(source, SourceLanguage.JAVA) {
        override fun step() {
            when {
                at("//") -> lineComment()
                at("/*") -> blockComment(nested = false)
                at("\"\"\"") -> textBlock()
                source[pos] == '"' -> quoted('"', keepContent = false)
                source[pos] == '\'' -> quoted('\'', keepContent = false)
                else -> keep()
            }
        }

        private fun textBlock() {
            blank(3)
            while (pos < source.length && !at("\"\"\"")) blank(if (source[pos] == '\\') 2 else 1)
            blank(3)
        }
    }

    private class KotlinLexer(source: String, private val keepStrings: Boolean) : Lexer(source, SourceLanguage.KOTLIN) {
        override fun step() = code()

        private fun text(count: Int = 1) = if (keepStrings) keep(count) else blank(count)

        private fun code(): Unit = when {
            at("//") -> lineComment()
            at("/*") -> blockComment(nested = true)
            at("\"\"\"") -> string(raw = true)
            source[pos] == '"' -> string(raw = false)
            source[pos] == '\'' -> quoted('\'', keepContent = keepStrings)
            else -> keep()
        }

        private fun string(raw: Boolean) {
            text(if (raw) 3 else 1)
            while (pos < source.length) {
                when {
                    raw && at("\"\"\"") -> {
                        text(3)
                        while (pos < source.length && source[pos] == '"') text()
                        return
                    }
                    !raw && source[pos] == '"' -> {
                        text()
                        return
                    }
                    !raw && source[pos] == '\\' -> text(2)
                    !raw && source[pos] == '\n' -> return
                    at("\${") -> template()
                    else -> text()
                }
            }
        }

        private fun template() {
            text(2)
            var depth = 0
            while (pos < source.length) {
                val c = source[pos]
                if (c == '}' && depth == 0) {
                    text()
                    return
                }
                if (c == '{') depth++
                if (c == '}') depth--
                code()
            }
        }
    }
}
