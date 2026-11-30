package org.polyfrost.gradle.features.publish

import java.math.BigInteger

class LenientVersion private constructor(
    val text: String,
    private val numbers: List<BigInteger>,
    private val preRelease: List<String>,
) : Comparable<LenientVersion> {
    val isSemver: Boolean get() = numbers.size == 3

    override fun compareTo(other: LenientVersion): Int {
        val size = maxOf(numbers.size, other.numbers.size)
        for (i in 0 until size) {
            val result = numbers.getOrElse(i) { BigInteger.ZERO }.compareTo(other.numbers.getOrElse(i) { BigInteger.ZERO })
            if (result != 0) return result
        }
        return comparePreRelease(preRelease, other.preRelease)
    }

    override fun equals(other: Any?): Boolean = other is LenientVersion && compareTo(other) == 0

    override fun hashCode(): Int = numbers.dropLastWhile { it.signum() == 0 }.hashCode() * 31 + preRelease.hashCode()

    override fun toString(): String = text

    companion object {
        private val PATTERN = Regex(
            """(\d+(?:\.\d+)*)(?:-([0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*))?(?:\+[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*)?""",
        )

        fun parse(text: String): LenientVersion? {
            val match = PATTERN.matchEntire(text) ?: return null
            val numbers = match.groupValues[1].split('.').map(::BigInteger)
            val pre = match.groupValues[2].takeIf(String::isNotEmpty)?.split('.').orEmpty()
            return LenientVersion(text, numbers, pre)
        }

        private fun comparePreRelease(a: List<String>, b: List<String>): Int {
            if (a.isEmpty() && b.isEmpty()) return 0
            if (a.isEmpty()) return 1
            if (b.isEmpty()) return -1
            for (i in 0 until minOf(a.size, b.size)) {
                val result = compareIdentifier(a[i], b[i])
                if (result != 0) return result
            }
            return a.size.compareTo(b.size)
        }

        private fun compareIdentifier(a: String, b: String): Int {
            val x = a.toBigIntegerOrNull()
            val y = b.toBigIntegerOrNull()
            return when {
                x != null && y != null -> x.compareTo(y)
                x != null -> -1
                y != null -> 1
                else -> a.compareTo(b)
            }
        }
    }
}
