package org.polyfrost.gradle.features.quality

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.ClassNode

/**
 * Finds GLFW and SDL constants that Minecraft's `InputConstants` has too.
 */
object InputConstantChecks {
    const val INPUT_CONSTANTS = "com/mojang/blaze3d/platform/InputConstants"

    // the prefix of a constant to the one of its counterparts in InputConstants
    private val families = mapOf(
        "org/lwjgl/glfw/GLFW" to mapOf("GLFW_KEY_" to "KEY_", "GLFW_MOUSE_BUTTON_" to "MOUSE_BUTTON_", "GLFW_MOD_" to "MOD_", "GLFW_" to ""),
        "org/lwjgl/sdl/SDLScancode" to mapOf("SDL_SCANCODE_" to "KEY_"),
        "org/lwjgl/sdl/SDLKeycode" to mapOf("SDLK_" to "KEYCODE_", "SDL_KMOD_" to "MOD_"),
        "org/lwjgl/sdl/SDLMouse" to mapOf("SDL_BUTTON_" to "MOUSE_BUTTON_"),
    )
    private val identifier = Regex("""\b(?:GLFW|SDL|SDLK)_\w+""")
    private val importLine = Regex("""\s*import\b.*""")

    val sources: Set<String> = families.keys

    /**
     * Maps each constant of the LWJGL classes in [libraries] to the one of the same kind and value in [inputConstants].
     */
    fun replacements(inputConstants: ClassNode, libraries: Iterable<ClassNode>): Map<String, String> {
        val own = constants(inputConstants)
        return libraries.flatMap { library ->
            constants(library).mapNotNull { (name, value) ->
                val (prefix, counterpart) = families.getValue(library.name).entries.firstOrNull { name.startsWith(it.key) } ?: return@mapNotNull null
                val sameName = counterpart + name.removePrefix(prefix)
                val match = if (own[sameName] == value) sameName else own.entries.firstOrNull { counterpart.isNotEmpty() && it.key.startsWith(counterpart) && it.value == value }?.key
                match?.let { name to it }
            }
        }.toMap()
    }

    fun find(source: String, language: SourceLanguage, replacements: Map<String, String>): List<CodeFinding> =
        SourceLexer.mask(source, language).lines().flatMapIndexed { index, line ->
            if (importLine.matches(line)) return@flatMapIndexed emptyList()
            identifier.findAll(line).mapNotNull { match ->
                val replacement = replacements[match.value] ?: return@mapNotNull null
                CodeFinding(
                    QualityRules.RAW_INPUT_CONSTANT,
                    index + 1,
                    "${match.value} belongs to the window library, which changes between Minecraft versions.",
                    "Use InputConstants.$replacement.",
                )
            }.toList()
        }

    private fun constants(type: ClassNode): Map<String, Int> =
        type.fields.filter { it.access and Opcodes.ACC_PUBLIC != 0 }.mapNotNull { field -> (field.value as? Int)?.let { field.name to it } }.toMap()
}
