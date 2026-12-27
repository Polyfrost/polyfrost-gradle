package org.polyfrost.gradle.features.validation

object ShaderChecks {
    private val stages = setOf("vsh", "fsh", "gsh", "csh", "vert", "frag", "geom", "comp")
    private val notCode = Regex("""//[^\n]*|/\*.*?\*/|(?m:^[ \t]*#(?:[^\n]*\\\n)*[^\n]*)""", RegexOption.DOT_MATCHES_ALL)
    private val layout = Regex("""\blayout\s*\(([^)]*)\)""")
    private val variable = Regex("""\s*(?:(?:flat|smooth|noperspective|centroid|invariant|precise|highp|mediump|lowp)\s+)*(in|out)\s+(?:\w+\s+)+((?!gl_)\w+)[\s\[\]\w]*""")
    private val location = Regex("""\blocation\s*=""")

    // the file name of a .glsl include says nothing about its use, and it has no version line
    fun isShader(path: String): Boolean = path.startsWith("assets/") && "/shaders/" in path && path.substringAfterLast('.') in stages

    /**
     * Whether Minecraft loads the shader at [path]: it replaces one of Minecraft's, or [names] from code and JSON has it.
     */
    fun isUsed(path: String, names: Set<String>): Boolean = path.startsWith("assets/minecraft/shaders/core/") ||
        path.startsWith("assets/minecraft/shaders/post/") || baseName(path) in names

    fun baseName(path: String): String = path.substringAfterLast('/').substringAfterLast(':').removeSuffix(".${path.substringAfterLast('.')}")

    fun version(file: String, text: String): List<Problem> = if (text.startsWith("#version ")) {
        emptyList()
    } else {
        listOf(Problem(ValidationRules.shaderVersion, file, 1, "${file.substringAfterLast('/')} does not start with its #version line."))
    }

    fun locations(file: String, text: String): List<Problem> {
        val code = notCode.replace(text) { match -> match.value.replace(Regex("[^\n]"), " ") }
        var depth = 0
        var start = 0
        val problems = mutableListOf<Problem>()
        for (i in code.indices) {
            when (code[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) start = i + 1
                ';' -> if (depth == 0) {
                    val statement = code.substring(start, i)
                    val name = variable.matchEntire(layout.replace(statement, ""))
                    if (name != null && layout.findAll(statement).none { location.containsMatchIn(it.value) }) {
                        val line = code.substring(0, start + statement.length - statement.trimStart().length).count { it == '\n' } + 1
                        problems += Problem(ValidationRules.shaderLocation, file, line, "${name.groupValues[1]} ${name.groupValues[2]} has no location.")
                    }
                    start = i + 1
                }
            }
        }
        return problems
    }
}
