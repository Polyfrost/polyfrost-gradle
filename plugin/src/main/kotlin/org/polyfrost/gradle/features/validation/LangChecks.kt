package org.polyfrost.gradle.features.validation

class LangFile(val path: String, val text: String)

object LangChecks {
    const val ENGLISH = "en_us.json"

    private val keyChars = Regex("[A-Za-z0-9_.-]+")
    private val fileExtensions = setOf(
        "json", "json5", "png", "svg", "jpg", "jpeg", "gif", "ogg", "wav", "mp3", "txt", "toml", "yml", "yaml",
        "properties", "cfg", "conf", "lang", "mcmeta", "nbt", "glsl", "fsh", "vsh", "ttf", "otf", "jar", "class",
        "kt", "java", "log", "dat", "bin", "zip", "html", "css", "js", "md", "ct", "accesswidener", "classtweaker",
    )

    fun check(
        modId: String,
        langFiles: List<LangFile>,
        constants: List<StringConstant>,
        resourceStrings: List<StringConstant> = emptyList(),
        ignoredKeys: Set<String> = emptySet(),
    ): List<Problem> {
        val problems = mutableListOf<Problem>()
        val parsed = langFiles.mapNotNull { file ->
            val doc = try {
                StrictJson.parse(file.text)
            } catch (_: JsonSyntaxException) {
                return@mapNotNull null
            }
            doc.duplicates.filter { it.path.isEmpty() }.forEach { duplicate ->
                problems += Problem(
                    ValidationRules.langDuplicateKey,
                    file.path,
                    duplicate.line,
                    "\"${duplicate.key}\" is defined twice in ${file.path.substringAfterLast('/')}, here and on line ${duplicate.firstLine}.",
                )
            }
            file to doc
        }
        val english = parsed.firstOrNull { (file, _) -> file.path.substringAfterLast('/') == ENGLISH }
        val englishKeys = (english?.second?.value as? Map<*, *>)?.keys?.map { it.toString() }?.toSet().orEmpty()
        val englishPath = english?.first?.path ?: "src/main/resources/assets/$modId/lang/$ENGLISH"

        missing(modId, constants.filter { it.value !in ignoredKeys }, englishKeys, englishPath, problems)
        if (english != null) unused(english.first, english.second, constants + resourceStrings, problems)
        if (english != null) {
            parsed.filter { it !== english }.forEach { (file, doc) ->
                doc.topLevelKeyLines.filterKeys { it !in englishKeys }.forEach { (key, line) ->
                    problems += Problem(
                        ValidationRules.langUnknownKey,
                        file.path,
                        line,
                        "\"$key\" is translated in ${file.path.substringAfterLast('/')}, but $ENGLISH does not define it.",
                    )
                }
            }
        }
        return problems
    }

    private fun missing(modId: String, constants: List<StringConstant>, keys: Set<String>, englishPath: String, problems: MutableList<Problem>) {
        val prefix = "$modId."
        constants.filter { looksLikeKey(it.value, prefix) }.distinct().forEach { constant ->
            val value = constant.value
            if (value in keys || keys.any { it.startsWith("$value.") }) return@forEach
            problems += Problem(
                ValidationRules.langMissingKey,
                constant.source,
                constant.line,
                "\"$value\" looks like a translation key of this mod, but $ENGLISH does not define it.",
                "Add \"$value\": \"<English text>\" to $englishPath, or rename the string if it is not a translation key.",
            )
        }
    }

    private fun unused(file: LangFile, doc: JsonDocument, constants: List<StringConstant>, problems: MutableList<Problem>) {
        val values = constants.map { it.value }.toSet()
        val prefixes = values.filter { it.length >= 3 }
        doc.topLevelKeyLines.forEach { (key, line) ->
            if (key in values) return@forEach
            val used = prefixes.any { p -> key.startsWith(p) && (p.endsWith('.') || p.endsWith('_') || key.getOrNull(p.length) == '.') }
            if (used) return@forEach
            problems += Problem(
                ValidationRules.langUnusedKey,
                file.path,
                line,
                "\"$key\" is defined in $ENGLISH, but no compiled class or resource uses it.",
            )
        }
    }

    private fun looksLikeKey(value: String, prefix: String): Boolean {
        if (!value.startsWith(prefix) || value.length <= prefix.length) return false
        if (!keyChars.matches(value) || value.endsWith('.') || ".." in value) return false
        // the last two, for names like config.json.tmp
        return value.lowercase().split('.').takeLast(2).none { it in fileExtensions }
    }
}
