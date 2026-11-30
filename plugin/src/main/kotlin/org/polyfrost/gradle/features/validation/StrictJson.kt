package org.polyfrost.gradle.features.validation

import java.math.BigDecimal

class JsonSyntaxException(val reason: String, val line: Int, val column: Int) :
    IllegalArgumentException("line $line, column $column: $reason")

data class DuplicateKey(val path: List<String>, val key: String, val line: Int, val firstLine: Int)

class JsonDocument(
    val value: Any?,
    val duplicates: List<DuplicateKey>,
    val topLevelKeyLines: Map<String, Int>,
    val lines: Map<List<String>, Int>,
) {
    fun lineOf(vararg path: String): Int? = lines[path.toList()]
}

object StrictJson {
    fun parse(text: String, allowComments: Boolean = false): JsonDocument = Parser(text, allowComments).document()

    private class Parser(private val text: String, private val allowComments: Boolean) {
        private var pos = if (text.startsWith('\uFEFF')) 1 else 0
        private var line = 1
        private var lineStart = pos
        private val duplicates = mutableListOf<DuplicateKey>()
        private val topLevelKeyLines = linkedMapOf<String, Int>()
        private val lines = hashMapOf<List<String>, Int>()

        fun document(): JsonDocument {
            skipWhitespace()
            val value = value(emptyList())
            skipWhitespace()
            if (pos < text.length) fail("unexpected '${text[pos]}' after the end of the JSON value")
            return JsonDocument(value, duplicates, topLevelKeyLines, lines)
        }

        private fun value(path: List<String>): Any? {
            if (pos >= text.length) fail("unexpected end of file, expected a value")
            lines.putIfAbsent(path, line)
            return when (val c = text[pos]) {
                '{' -> obj(path)
                '[' -> array(path)
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') number() else fail("unexpected '$c', expected a value")
            }
        }

        private fun obj(path: List<String>): Map<String, Any?> {
            val result = linkedMapOf<String, Any?>()
            val seen = hashMapOf<String, Int>()
            pos++
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                if (peek() != '"') fail("expected a quoted key")
                val keyLine = line
                val key = string()
                skipWhitespace()
                expect(':')
                skipWhitespace()
                val child = value(path + key)
                val first = seen[key]
                if (first != null) {
                    duplicates += DuplicateKey(path, key, keyLine, first)
                } else {
                    seen[key] = keyLine
                    if (path.isEmpty()) topLevelKeyLines[key] = keyLine
                }
                result[key] = child
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }
                    else -> fail("expected ',' or '}'")
                }
                skipWhitespace()
                if (peek() == '}') fail("trailing comma before '}'")
            }
        }

        private fun array(path: List<String>): List<Any?> {
            val result = mutableListOf<Any?>()
            pos++
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return result
            }
            while (true) {
                skipWhitespace()
                result += value(path + result.size.toString())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return result
                    }
                    else -> fail("expected ',' or ']'")
                }
                skipWhitespace()
                if (peek() == ']') fail("trailing comma before ']'")
            }
        }

        private fun string(): String {
            pos++
            val out = StringBuilder()
            while (true) {
                if (pos >= text.length) fail("unterminated string")
                val c = text[pos++]
                when {
                    c == '"' -> return out.toString()
                    c == '\\' -> out.append(escape())
                    c < ' ' -> {
                        pos--
                        fail("control character inside a string; escape it, e.g. \\n")
                    }
                    else -> out.append(c)
                }
            }
        }

        private fun escape(): Char {
            if (pos >= text.length) fail("unterminated escape sequence")
            return when (val c = text[pos++]) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    if (pos + 4 > text.length) fail("incomplete \\u escape")
                    val hex = text.substring(pos, pos + 4)
                    if (hex.any { Character.digit(it, 16) < 0 }) fail("invalid \\u escape \\u$hex")
                    pos += 4
                    hex.toInt(16).toChar()
                }
                else -> {
                    pos--
                    fail("invalid escape \\$c")
                }
            }
        }

        private fun number(): BigDecimal {
            val start = pos
            if (peek() == '-') pos++
            when {
                peek() == '0' -> pos++
                peek() in '1'..'9' -> while (peek() in '0'..'9') pos++
                else -> fail("invalid number")
            }
            if (peek() == '.') {
                pos++
                if (peek() !in '0'..'9') fail("expected a digit after '.'")
                while (peek() in '0'..'9') pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                pos++
                if (peek() == '+' || peek() == '-') pos++
                if (peek() !in '0'..'9') fail("expected a digit in the exponent")
                while (peek() in '0'..'9') pos++
            }
            return BigDecimal(text.substring(start, pos))
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!text.startsWith(word, pos)) fail("unexpected '${text[pos]}', expected a value")
            pos += word.length
            return result
        }

        private fun expect(c: Char) {
            if (peek() != c) fail("expected '$c'")
            pos++
        }

        private fun peek(): Char = if (pos < text.length) text[pos] else '\u0000'

        private fun skipWhitespace() {
            while (pos < text.length) {
                when (text[pos]) {
                    ' ', '\t', '\r' -> pos++
                    '\n' -> {
                        pos++
                        line++
                        lineStart = pos
                    }
                    '/' -> when {
                        allowComments && text.startsWith("//", pos) -> skipLineComment()
                        allowComments && text.startsWith("/*", pos) -> skipBlockComment()
                        else -> return
                    }
                    '#' -> if (allowComments) skipLineComment() else return
                    else -> return
                }
            }
        }

        private fun skipLineComment() {
            while (pos < text.length && text[pos] != '\n') pos++
        }

        private fun skipBlockComment() {
            val end = text.indexOf("*/", pos + 2)
            if (end < 0) fail("unterminated /* comment")
            while (pos < end + 2) {
                if (text[pos] == '\n') {
                    line++
                    lineStart = pos + 1
                }
                pos++
            }
        }

        private fun fail(reason: String): Nothing = throw JsonSyntaxException(reason, line, pos - lineStart + 1)
    }
}
