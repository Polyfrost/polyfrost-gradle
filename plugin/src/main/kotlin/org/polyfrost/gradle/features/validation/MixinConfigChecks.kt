package org.polyfrost.gradle.features.validation

import java.math.BigDecimal

object MixinConfigChecks {
    const val MIN_VERSION = "0.8"

    fun configsOf(modJson: Any?): List<String> {
        val mixins = (modJson as? Map<*, *>)?.get("mixins") as? List<*> ?: return emptyList()
        return mixins.mapNotNull { entry ->
            when (entry) {
                is String -> entry
                is Map<*, *> -> entry["config"] as? String
                else -> null
            }
        }
    }

    fun check(file: String, text: String, requiredJava: Int, optional: Boolean = false): List<Problem> {
        val doc = try {
            StrictJson.parse(text, allowComments = true)
        } catch (_: JsonSyntaxException) {
            return emptyList()
        }
        val root = doc.value as? Map<*, *> ?: return emptyList()
        val problems = mutableListOf<Problem>()
        if (!optional && root["required"] != true) {
            val found = root["required"]?.let { "\"required\" is $it" } ?: "it has no \"required\""
            problems += Problem(
                ValidationRules.mixinConfigRequired,
                file,
                doc.lineOf("required") ?: 1,
                "Mixin config ${name(file)} must be required, but $found.",
            )
        }
        val defaultRequire = (root["injectors"] as? Map<*, *>)?.get("defaultRequire")
        if (!optional && (defaultRequire !is BigDecimal || defaultRequire < BigDecimal.ONE)) {
            val found = defaultRequire?.let { "injectors.defaultRequire is $it" } ?: "it has no injectors.defaultRequire"
            problems += Problem(
                ValidationRules.mixinDefaultRequire,
                file,
                doc.lineOf("injectors", "defaultRequire") ?: doc.lineOf("injectors") ?: 1,
                "Mixin config ${name(file)} must make every injector required, but $found.",
            )
        }
        val expected = "JAVA_$requiredJava"
        val level = root["compatibilityLevel"]
        if (level != expected) {
            val found = level?.let { "\"compatibilityLevel\" is \"$it\"" } ?: "it has no \"compatibilityLevel\""
            problems += Problem(
                ValidationRules.mixinCompatibilityLevel,
                file,
                doc.lineOf("compatibilityLevel") ?: 1,
                "This Minecraft version compiles for Java $requiredJava, so mixin config ${name(file)} needs $expected, but $found.",
                "Set \"compatibilityLevel\": \"\${java}\"; polyfrost-gradle expands it to $expected here and to the right level on every other version.",
            )
        }
        val minVersion = root["minVersion"]
        if (minVersion != MIN_VERSION) {
            val found = minVersion?.let { "\"minVersion\" is \"$it\"" } ?: "it has no \"minVersion\""
            problems += Problem(
                ValidationRules.mixinMinVersion,
                file,
                doc.lineOf("minVersion") ?: 1,
                "Mixin config ${name(file)} must set \"minVersion\": \"$MIN_VERSION\", but $found.",
            )
        }
        return problems
    }

    /**
     * Flags class lists in a source mixin config, since Fletching Table fills them in from the compiled classes.
     */
    fun listed(file: String, text: String): List<Problem> {
        val doc = try {
            StrictJson.parse(text, allowComments = true)
        } catch (_: JsonSyntaxException) {
            return emptyList()
        }
        val root = doc.value as? Map<*, *> ?: return emptyList()
        return listOf("mixins", "client", "server").filter { (root[it] as? List<*>).orEmpty().isNotEmpty() }.map { side ->
            Problem(
                ValidationRules.mixinListed,
                file,
                doc.lineOf(side) ?: 1,
                "Mixin config ${name(file)} lists classes under \"$side\", but Fletching Table adds every @Mixin class compiled for the node.",
            )
        }
    }

    private fun name(file: String): String = file.substringAfterLast('/')
}
