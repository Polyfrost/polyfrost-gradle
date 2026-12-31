package org.polyfrost.gradle.features.format

import com.diffplug.gradle.spotless.SpotlessExtension
import com.diffplug.spotless.FormatterFunc
import java.io.Serializable
import org.polyfrost.gradle.features.quality.SourceLanguage

object JavaFormat {
    const val GLOB = "src/**/*.java"
    const val OFF_TAG = "@polyfrost-stonecutter-off"
    const val ON_TAG = "@polyfrost-stonecutter-on"
    private const val PREFIX = "org.eclipse.jdt.core.formatter."
    private const val OFF_LINE = "// $OFF_TAG"
    private const val ON_LINE = "// $ON_TAG"
    private const val OFF_INLINE = "/* $OFF_TAG */"
    private const val ON_INLINE = "/* $ON_TAG */"
    private const val INDENT = 4

    private val stonecutterMarker = Regex("""(//[?$~]|/\*[?$~])""")

    val eclipse: Map<String, String> = linkedMapOf(
        "tabulation.char" to "space",
        "tabulation.size" to "$INDENT",
        "indentation.size" to "$INDENT",
        "continuation_indentation" to "2",
        "continuation_indentation_for_array_initializer" to "2",
        "lineSplit" to "1000",
        "comment.line_length" to "1000",
        "join_wrapped_lines" to "false",
        "join_lines_in_comments" to "false",
        "join_line_comments" to "false",
        "alignment_for_arguments_in_annotation" to "16",
        "comment.format_line_comments" to "false",
        "comment.format_block_comments" to "false",
        "comment.format_javadoc_comments" to "false",
        "comment.format_header" to "false",
        "format_line_comment_starting_on_first_column" to "false",
        "comment.preserve_white_space_between_code_and_line_comments" to "true",
        "never_indent_line_comments_on_first_column" to "true",
        "never_indent_block_comments_on_first_column" to "true",
        "indent_empty_lines" to "false",
        "number_of_empty_lines_to_preserve" to "1",
        // -1 removes the lines there, 0 would keep up to number_of_empty_lines_to_preserve
        "blank_lines_before_first_class_body_declaration" to "-1",
        "blank_lines_after_last_class_body_declaration" to "-1",
        "number_of_blank_lines_at_beginning_of_method_body" to "-1",
        "number_of_blank_lines_at_end_of_method_body" to "-1",
        "number_of_blank_lines_at_beginning_of_code_block" to "-1",
        "number_of_blank_lines_at_end_of_code_block" to "-1",
        "keep_simple_if_on_one_line" to "true",
        "keep_then_statement_on_same_line" to "true",
        "keep_simple_for_body_on_same_line" to "true",
        "keep_simple_while_body_on_same_line" to "true",
        "keep_simple_do_while_body_on_same_line" to "true",
        "keep_else_statement_on_same_line" to "true",
        "alignment_for_enum_constants" to "16",
        "alignment_for_assignment" to "16",
        "alignment_for_conditional_expression" to "16",
        "alignment_for_conditional_expression_chain" to "16",
        "keep_method_body_on_one_line" to "one_line_preserve",
        "keep_lambda_body_block_on_one_line" to "one_line_preserve",
        "keep_type_declaration_on_one_line" to "one_line_preserve",
        "keep_anonymous_type_declaration_on_one_line" to "one_line_preserve",
        "keep_if_then_body_block_on_one_line" to "one_line_preserve",
        "keep_loop_body_block_on_one_line" to "one_line_preserve",
        "keep_enum_declaration_on_one_line" to "one_line_preserve",
        "keep_enum_constant_declaration_on_one_line" to "one_line_preserve",
        "keep_record_declaration_on_one_line" to "one_line_preserve",
        "keep_record_constructor_on_one_line" to "one_line_preserve",
        "keep_annotation_declaration_on_one_line" to "one_line_preserve",
        "keep_switch_body_block_on_one_line" to "one_line_preserve",
        "keep_switch_case_with_arrow_on_one_line" to "one_line_preserve",
        "parentheses_positions_in_method_invocation" to "preserve_positions",
        "parentheses_positions_in_method_delcaration" to "preserve_positions",
        "parentheses_positions_in_enum_constant_declaration" to "preserve_positions",
        "parentheses_positions_in_record_declaration" to "preserve_positions",
        "parentheses_positions_in_annotation" to "preserve_positions",
        "parentheses_positions_in_lambda_declaration" to "preserve_positions",
        "parentheses_positions_in_if_while_statement" to "preserve_positions",
        "parentheses_positions_in_for_statment" to "preserve_positions",
        "parentheses_positions_in_switch_statement" to "preserve_positions",
        "parentheses_positions_in_try_clause" to "preserve_positions",
        "parentheses_positions_in_catch_clause" to "preserve_positions",
        "use_on_off_tags" to "true",
        "disabling_tag" to OFF_TAG,
        "enabling_tag" to ON_TAG,
    )

    fun eclipseProperties(): String = eclipse.entries.joinToString("\n") { (key, value) -> "$PREFIX$key=$value" }

    val importGroups: List<String> = listOf("", "javax|java", "\\#")

    fun configure(spotless: SpotlessExtension, target: Any, imports: Boolean = false) {
        spotless.java {
            target(target)
            if (imports) {
                removeUnusedImports()
                importOrder(*importGroups.toTypedArray())
            }
            toggleOffOn()
            custom("argumentLines", ArgumentLines.Step(SourceLanguage.JAVA))
            custom("conditionEdges", ConditionEdges.Step(SourceLanguage.JAVA))
            custom("stonecutterProtect", Protect())
            eclipse().configProperties(eclipseProperties())
            custom("stonecutterUnprotect", Unprotect())
            custom("stonecutterCommentIndent", CommentIndent())
            custom("memberSpacing", MemberSpacing.Step())
            trimTrailingWhitespace()
            endWithNewline()
        }
    }

    fun protect(text: String): String {
        val lines = text.split('\n')
        val layout = StonecutterIndent.Layout(text, lines, SourceLanguage.JAVA)
        val out = ArrayList<String>(lines.size + 16)
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val marker = layout.marker(i)?.substring(3)?.trim()
            val scoped = marker != null && !marker.endsWith("{") && marker != "}"
            val inline = marker == null && !layout.continues(i) && stonecutterMarker.containsMatchIn(line) && !line.trimEnd().endsWith("{")
            if (!scoped && !inline) {
                out += line
                i++
                continue
            }
            var next = i + 1
            while (next < lines.size && lines[next].isBlank()) next++
            if (next == lines.size) {
                out += line
                i++
                continue
            }
            var last = next
            while (last + 1 < lines.size && layout.continues(last + 1)) last++
            val afterIndex = (next + 1 until lines.size).firstOrNull { lines[it].isNotBlank() }
            // Eclipse would pull a brace on a line of its own onto the line the condition applies to
            if (scoped && last == next && afterIndex != null && lines[afterIndex].trim() == "{") last = afterIndex
            if (scoped && last == next && !layout.continues(next) && !layout.startsComment(next)) {
                for (j in i until next) out += lines[j]
                val content = lines[next].trimStart()
                val after = afterIndex?.let { lines[it].trimStart() }.orEmpty()
                // Eclipse moves annotations to lines of their own and commas onto the line before, so only then is the line fenced,
                // from inside it so Eclipse still indents it, though without wrap indentation
                val fence = '@' in content || listOf(content, after).any { it.startsWith(",") || it.startsWith(";") }
                out += if (fence) lines[next].removeSuffix(content) + OFF_INLINE + content + ON_INLINE else lines[next]
            } else {
                // an off tag before a line that starts inside a comment would land in that comment
                val first = if (layout.continues(i)) i + 1 else i
                for (j in i until first) out += lines[j]
                out += OFF_LINE
                for (j in first..last) out += lines[j]
                out += ON_LINE
            }
            i = last + 1
        }
        return out.joinToString("\n")
    }

    fun unprotect(text: String): String = text.split('\n')
        .filterNot { it.trim() == OFF_LINE || it.trim() == ON_LINE }
        .joinToString("\n") { it.replace(OFF_INLINE, "").replace(ON_INLINE, "") }

    fun alignComments(text: String): String {
        val lines = StonecutterIndent.align(text, SourceLanguage.JAVA).split('\n').toMutableList()
        // from the end, so a comment above another comment follows the moved one
        for (i in lines.indices.reversed()) {
            val line = lines[i]
            val body = line.trimStart()
            val indent = line.length - body.length
            if (!body.startsWith("//") || indent % INDENT == 0) continue
            val next = lines.subList(i + 1, lines.size).firstOrNull { it.isNotBlank() } ?: continue
            lines[i] = " ".repeat(next.length - next.trimStart().length) + body
        }
        return lines.joinToString("\n")
    }

    class Protect : FormatterFunc, Serializable {
        override fun apply(input: String): String = protect(input)
    }

    class Unprotect : FormatterFunc, Serializable {
        override fun apply(input: String): String = unprotect(input)
    }

    class CommentIndent : FormatterFunc, Serializable {
        override fun apply(input: String): String = alignComments(input)
    }
}
