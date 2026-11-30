package org.polyfrost.gradle

import org.gradle.api.JavaVersion

object JavaLevels {
    fun forMinecraft(compareTo: (String) -> Int): JavaVersion = when {
        compareTo("26.1") >= 0 -> JavaVersion.VERSION_25
        compareTo("1.20.5") >= 0 -> JavaVersion.VERSION_21
        compareTo("1.18") >= 0 -> JavaVersion.VERSION_17
        compareTo("1.17") >= 0 -> JavaVersion.VERSION_16
        else -> JavaVersion.VERSION_25
    }

    fun forMinecraft(version: String): JavaVersion = forMinecraft { other -> McVersions.compare(version, other) }
}

object McVersions {
    fun compare(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        for (i in 0 until maxOf(left.size, right.size)) {
            val result = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
            if (result != 0) return result
        }
        return 0
    }

    private fun parts(version: String): List<Int> =
        version.substringBefore('-').substringBefore('+').split('.').map { it.toIntOrNull() ?: 0 }
}
