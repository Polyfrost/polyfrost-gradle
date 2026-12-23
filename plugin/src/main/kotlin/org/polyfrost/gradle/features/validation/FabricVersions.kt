package org.polyfrost.gradle.features.validation

object FabricVersions {
    private val operators = listOf(">=", "<=", ">", "<", "=", "^", "~")

    fun compare(a: String, b: String): Int {
        val left = split(a)
        val right = split(b)
        for (i in 0 until maxOf(left.core.size, right.core.size)) {
            val result = left.core.getOrElse(i) { 0 }.compareTo(right.core.getOrElse(i) { 0 })
            if (result != 0) return result
        }
        return comparePre(left.pre, right.pre)
    }

    fun lowerBound(predicate: Any?): String? = when (predicate) {
        is String -> lowerBoundOf(predicate)
        is List<*> -> {
            val bounds = predicate.map { lowerBoundOf(it as? String ?: return null) }
            if (bounds.isEmpty() || bounds.any { it == null }) null else bounds.filterNotNull().minWithOrNull(::compare)
        }
        else -> null
    }

    private fun lowerBoundOf(predicate: String): String? {
        val bounds = predicate.trim().split(Regex("\\s+")).filter(String::isNotEmpty).mapNotNull(::termBound)
        return bounds.maxWithOrNull(::compare)
    }

    private fun termBound(term: String): String? {
        if (term == "*") return null
        val op = operators.firstOrNull(term::startsWith) ?: ""
        if (op == "<" || op == "<=") return null
        val version = term.removePrefix(op)
        if (version.isEmpty() || !version.first().isDigit()) return null
        return version.split('.').takeWhile { it != "x" && it != "X" && it != "*" }.joinToString(".").ifEmpty { null }
    }

    /**
     * Whether [predicate] from a depends block allows [version]. A term this doesn't understand allows everything.
     */
    fun matches(predicate: Any?, version: String): Boolean = when (predicate) {
        is String -> predicate.trim().split(Regex("\\s+")).all { termAllows(it, version) }
        is List<*> -> predicate.any { matches(it, version) }
        else -> true
    }

    private fun termAllows(term: String, version: String): Boolean {
        val op = operators.firstOrNull(term::startsWith) ?: ""
        val bound = term.removePrefix(op)
        if (bound.isEmpty() || !bound.first().isDigit()) return true
        val parts = bound.split('.')
        val fixed = parts.takeWhile { it != "x" && it != "X" && it != "*" }
        if (fixed.size < parts.size) return sharesCore(fixed.joinToString("."), version, fixed.size)
        val order = compare(version, bound)
        return when (op) {
            ">=" -> order >= 0
            "<=" -> order <= 0
            ">" -> order > 0
            "<" -> order < 0
            "^" -> order >= 0 && sharesCore(bound, version, 1)
            "~" -> order >= 0 && sharesCore(bound, version, 2)
            else -> order == 0
        }
    }

    private fun sharesCore(a: String, b: String, count: Int): Boolean {
        val left = split(a).core
        val right = split(b).core
        return (0 until count).all { left.getOrElse(it) { 0 } == right.getOrElse(it) { 0 } }
    }

    private class Parts(val core: List<Int>, val pre: String?)

    private fun split(version: String): Parts {
        val noBuild = version.substringBefore('+')
        val core = noBuild.substringBefore('-')
        val pre = if ('-' in noBuild) noBuild.substringAfter('-') else null
        return Parts(core.split('.').map { it.toIntOrNull() ?: 0 }, pre)
    }

    private fun comparePre(a: String?, b: String?): Int {
        if (a == b) return 0
        if (a == null) return 1
        if (b == null) return -1
        val left = a.split('.')
        val right = b.split('.')
        for (i in 0 until maxOf(left.size, right.size)) {
            val l = left.getOrNull(i) ?: return -1
            val r = right.getOrNull(i) ?: return 1
            val ln = l.toIntOrNull()
            val rn = r.toIntOrNull()
            val result = when {
                ln != null && rn != null -> ln.compareTo(rn)
                ln != null -> -1
                rn != null -> 1
                else -> l.compareTo(r)
            }
            if (result != 0) return result
        }
        return 0
    }
}
