package org.polyfrost.gradle.features.lifecycle

import com.google.gson.JsonParser
import java.io.File
import java.util.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.RuleCatalog
import org.polyfrost.gradle.Severity

@DisableCachingByDefault(because = "It only prints.")
abstract class PolyfrostRulesTask : DefaultTask() {
    @get:Internal
    abstract val mixinLint: ConfigurableFileCollection

    @TaskAction
    fun print() {
        val groups = RuleCatalog.byFeature.filterValues { it.isNotEmpty() }.toMutableMap()
        val mixin = runCatching { mixinLint.files.flatMap(::readMixinLintRules) }
        mixin.onSuccess { if (it.isNotEmpty()) groups[MIXIN_LINT] = it }
        println(RulesText.render(groups))
        mixin.onFailure {
            logger.warn(
                "Could not resolve $MIXIN_LINT to list its Error Prone rules (${it.message}). " +
                    "Check your network, or that the polyfrost-gradle version is published.",
            )
        }
    }

    companion object {
        const val MIXIN_LINT = "mixin-lint"
        private const val RULES_JSON = "org/polyfrost/lint/mixin/rules.json"

        fun readMixinLintRules(jar: File): List<Rule> {
            if (!jar.isFile || jar.extension != "jar") return emptyList()
            ZipFile(jar).use { zip ->
                val entry = zip.getEntry(RULES_JSON) ?: return emptyList()
                val json = zip.getInputStream(entry).reader(Charsets.UTF_8).use { it.readText() }
                return JsonParser.parseString(json).asJsonArray.map { element ->
                    val obj = element.asJsonObject
                    Rule(
                        id = obj.get("id").asString,
                        tool = "errorprone",
                        severity = Severity.valueOf(obj.get("severity").asString),
                        summary = obj.get("summary").asString,
                        fix = obj.get("fix").asString,
                    )
                }
            }
        }
    }
}

object RulesText {
    fun render(groups: Map<String, List<Rule>>): String = buildString {
        val total = groups.values.sumOf { it.size }
        appendLine("polyfrost-gradle rules: $total in ${groups.size} groups.")
        groups.forEach { (group, rules) ->
            appendLine()
            appendLine("== $group (${rules.size})")
            rules.forEach { rule ->
                appendLine("${rule.id} [${rule.tool}, ${rule.severity}]")
                appendLine("  Why: ${rule.summary}")
                appendLine("  Fix: ${rule.fix}")
            }
        }
    }.trimEnd()
}
