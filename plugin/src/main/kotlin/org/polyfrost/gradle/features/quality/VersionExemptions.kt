package org.polyfrost.gradle.features.quality

data class VersionExemption(val predicate: String, val name: String, val reason: String)

object VersionExemptions {
    val javacLint: List<VersionExemption> = emptyList()

    val alwaysOffJavacLint: List<String> = listOf("classfile", "processing")

    val kotlinWarnings: List<VersionExemption> = listOf(
        VersionExemption(
            "> 1.8.9",
            "USELESS_ELVIS",
            "Modern Minecraft jars mark fields like Minecraft.options as non-null, while 1.8.9 exposes them as platform types, so shared null fallbacks warn only on modern nodes.",
        ),
        VersionExemption(
            "> 1.8.9",
            "SENSELESS_COMPARISON",
            "Same cause as USELESS_ELVIS: shared null checks against fields that only modern Minecraft marks as non-null.",
        ),
        VersionExemption(
            "> 1.8.9",
            "UNNECESSARY_SAFE_CALL",
            "Same cause as USELESS_ELVIS: shared safe calls on fields that only modern Minecraft marks as non-null.",
        ),
    )

    fun javacArgs(eval: (String) -> Boolean): List<String> =
        listOf("-Xlint:all") + alwaysOffJavacLint.map { "-Xlint:-$it" } +
            javacLint.filter { eval(it.predicate) }.map { "-Xlint:-${it.name}" }

    fun kotlinArgs(eval: (String) -> Boolean): List<String> =
        kotlinWarnings.filter { eval(it.predicate) }.map { "-Xwarning-level=${it.name}:disabled" }
}
