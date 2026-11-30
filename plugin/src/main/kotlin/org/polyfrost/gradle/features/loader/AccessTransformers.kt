package org.polyfrost.gradle.features.loader

object AccessTransformers {
    const val PATH = "META-INF/accesstransformer.cfg"

    private val whitespace = Regex("\\s+")

    fun fromClassTweaker(text: String): String {
        val lines = text.lineSequence().mapNotNull(::convert).distinct().toList()
        return if (lines.isEmpty()) "" else lines.joinToString("\n", postfix = "\n")
    }

    fun convert(line: String): String? {
        val parts = line.substringBefore('#').trim().split(whitespace).filter(String::isNotEmpty)
        if (parts.size < 3) return null
        val modifier = when (parts[0].removePrefix("transitive-")) {
            "accessible" -> "public"
            "extendable", "mutable" -> "public-f"
            else -> return null
        }
        val owner = parts[2].replace('/', '.')
        return when (parts[1]) {
            "class" -> "$modifier $owner"
            "field" -> parts.getOrNull(3)?.let { "$modifier $owner $it" }
            "method" -> if (parts.size >= 5) "$modifier $owner ${parts[3]}${parts[4]}" else null
            else -> null
        }
    }

    fun unsupported(text: String): List<String> = text.lineSequence()
        .map { it.substringBefore('#').trim() }
        .filter { it.isNotEmpty() && !it.startsWith("classTweaker") && !it.startsWith("accessWidener") && convert(it) == null }
        .toList()
}
