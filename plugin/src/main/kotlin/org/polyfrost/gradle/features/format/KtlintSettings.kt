package org.polyfrost.gradle.features.format

object KtlintSettings {
    const val VERSION = "1.8.0"

    val disabledRules: List<String> = listOf(
        "import-ordering",
        "no-unused-imports",
        "no-wildcard-imports",
        "comment-spacing",
        "comment-wrapping",
        "discouraged-comment-location",
        "no-single-line-block-comment",
        "block-comment-initial-star-alignment",
        "no-consecutive-comments",
        "kdoc",
        "kdoc-wrapping",
        "type-argument-comment",
        "type-parameter-comment",
        "value-argument-comment",
        "value-parameter-comment",
        "filename",
        "package-name",
        "class-naming",
        "function-naming",
        "property-naming",
        "backing-property-naming",
        "enum-entry-name-case",
        "annotation-spacing",
        "no-empty-file",
        "mixed-condition-operators",
        "class-signature",
        "function-expression-body",
        "trailing-comma-on-call-site",
        "trailing-comma-on-declaration-site",
        "multiline-if-else",
        "function-signature",
        "fun-keyword-spacing",
        // like the Eclipse settings, never move code to another line: that breaks the line a Stonecutter comment applies to
        "annotation",
        "argument-list-wrapping",
        "binary-expression-wrapping",
        "chain-wrapping",
        "condition-wrapping",
        "context-receiver-list-wrapping",
        "context-receiver-wrapping",
        "enum-wrapping",
        "function-literal",
        "multiline-loop",
        "parameter-list-wrapping",
        "parameter-wrapping",
        "property-wrapping",
        "statement-wrapping",
        "wrapping",
        "curly-spacing",
        "colon-spacing",
        // these demand a blank line, also next to a Stonecutter comment
        "blank-line-between-when-conditions",
        "spacing-between-declarations-with-annotations",
        "spacing-between-declarations-with-comments",
    )

    // on by default only in ktlint's own code style
    private val enabledRules = listOf("no-empty-first-line-in-class-body", "no-empty-first-line-in-method-block")

    val overrides: Map<String, String> = linkedMapOf(
        "ktlint_code_style" to "intellij_idea",
        "indent_style" to "space",
        "indent_size" to "4",
        "max_line_length" to "off",
    ) + disabledRules.associate { "ktlint_standard_$it" to "disabled" } + enabledRules.associate { "ktlint_standard_$it" to "enabled" }

    val importRules: List<String> = listOf("import-ordering", "no-unused-imports")

    val importOverrides: Map<String, String> = overrides + importRules.associate { "ktlint_standard_$it" to "enabled" }
}
