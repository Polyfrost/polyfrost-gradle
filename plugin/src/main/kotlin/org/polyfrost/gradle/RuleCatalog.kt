package org.polyfrost.gradle

enum class Severity { ERROR, WARNING }

data class Rule(
    val id: String,
    val tool: String,
    val severity: Severity,
    val summary: String,
    val fix: String,
)

object RuleCatalog {
    val all: List<Rule> get() = Features.all.flatMap { it.rules }

    val byFeature: Map<String, List<Rule>> get() = Features.all.associate { it.name to it.rules }

    fun find(id: String): Rule? = all.firstOrNull { it.id == id }
}
