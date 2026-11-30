package org.polyfrost.gradle.features.loader

object MavenRanges {
    const val ANY = "[0,)"

    private val whitespace = Regex("\\s+")

    fun fromFabric(predicate: String): String? {
        val alternatives = predicate.split("||").map(String::trim)
        if (alternatives.any(String::isEmpty)) return null
        val ranges = alternatives.map { group(it) ?: return null }
        return if (ANY in ranges) ANY else ranges.distinct().joinToString(",")
    }

    fun fromFabric(predicates: List<String>): String? {
        if (predicates.isEmpty()) return null
        val ranges = predicates.map { fromFabric(it) ?: return null }
        return if (ANY in ranges) ANY else ranges.distinct().joinToString(",")
    }

    private class Bound(val version: String, val inclusive: Boolean)

    private fun group(text: String): String? {
        var lower: Bound? = null
        var upper: Bound? = null
        for (term in text.split(whitespace).filter(String::isNotEmpty)) {
            when {
                term == "*" -> continue
                term.startsWith(">=") -> lower = Bound(version(term.drop(2)) ?: return null, true)
                term.startsWith("<=") -> upper = Bound(version(term.drop(2)) ?: return null, true)
                term.startsWith(">") -> lower = Bound(version(term.drop(1)) ?: return null, false)
                term.startsWith("<") -> upper = Bound(version(term.drop(1)) ?: return null, false)
                term.startsWith("~") -> {
                    val v = version(term.drop(1)) ?: return null
                    lower = Bound(v, true)
                    upper = Bound(bump(v, 1) ?: return null, false)
                }
                term.startsWith("^") -> {
                    val v = version(term.drop(1)) ?: return null
                    lower = Bound(v, true)
                    upper = Bound(bump(v, 0) ?: return null, false)
                }
                else -> {
                    val v = version(term.removePrefix("=")) ?: return null
                    val wildcard = v.split('.').indexOfFirst { it == "x" || it == "X" || it == "*" }
                    if (wildcard < 0) {
                        lower = Bound(v, true)
                        upper = Bound(v, true)
                    } else {
                        if (wildcard == 0) continue
                        val base = v.split('.').take(wildcard).joinToString(".")
                        lower = Bound(base, true)
                        upper = Bound(bump(base, wildcard - 1) ?: return null, false)
                    }
                }
            }
        }
        val low = lower
        val high = upper
        return when {
            low == null && high == null -> ANY
            low != null && high != null && low.version == high.version && low.inclusive && high.inclusive -> "[${low.version}]"
            else -> buildString {
                append(if (low?.inclusive == true) '[' else '(')
                append(low?.version.orEmpty())
                append(',')
                append(high?.version.orEmpty())
                append(if (high?.inclusive == true) ']' else ')')
            }
        }
    }

    private fun version(text: String): String? = text.trim().takeIf { it.isNotEmpty() && it.none { c -> c == ',' || c == '[' || c == ']' || c == '(' || c == ')' } }

    private fun bump(version: String, index: Int): String? {
        val parts = version.substringBefore('-').substringBefore('+').split('.')
        if (index >= parts.size) return bump(version, parts.size - 1)
        val number = parts[index].toIntOrNull() ?: return null
        return (parts.take(index) + (number + 1).toString()).joinToString(".")
    }
}
