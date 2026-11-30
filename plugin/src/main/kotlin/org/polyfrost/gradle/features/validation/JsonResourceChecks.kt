package org.polyfrost.gradle.features.validation

object JsonResourceChecks {
    fun isJsonResource(path: String): Boolean = path.endsWith(".json") || path.endsWith(".mcmeta")

    fun check(file: String, text: String, allowComments: Boolean = false): List<Problem> = try {
        StrictJson.parse(text, allowComments)
        emptyList()
    } catch (e: JsonSyntaxException) {
        listOf(
            Problem(
                ValidationRules.jsonSyntax,
                file,
                e.line,
                "${file.substringAfterLast('/')} is not valid JSON: ${e.reason} (column ${e.column}).",
            ),
        )
    }
}
