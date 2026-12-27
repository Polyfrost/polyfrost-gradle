package org.polyfrost.gradle.features.quality

import org.objectweb.asm.Type
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodInsnNode

/**
 * Finds OpenGL and Vulkan calls that Minecraft has an equivalent for.
 */
object GraphicsCalls {
    private const val MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;"
    private const val STATE_MANAGER = "GlStateManager"
    private val packages = listOf("com/mojang/blaze3d/", "com/mojang/renderpearl/")
    private val function = Regex("""n?((?:gl|vk)[A-Z]\w*)""")
    private val capabilityCalls = setOf("glEnable", "glDisable", "glIsEnabled")

    // the rest manages Minecraft's own Vulkan objects, such as barriers and queues, which its API leaves out
    private val vulkanRendering = Regex(
        """vkCmd(?!PipelineBarrier)\w+|vk(?:Create|Destroy)(?:Buffer|Image|ImageView|Sampler|ShaderModule|GraphicsPipelines|Pipeline|QueryPool)""",
    )

    fun isRenderer(className: String): Boolean = packages.any(className::startsWith)

    /**
     * What Minecraft's renderer wraps: [functions] maps each one it calls to a `GlStateManager` method or a class for it.
     */
    class Wrappers(val functions: Map<String, String>, val capabilities: Set<Int>, val hasDevice: Boolean)

    /**
     * Reads what Minecraft can do from what its own renderer calls. A function it never calls has no equivalent.
     */
    fun wrappers(renderer: Iterable<ClassNode>): Wrappers {
        val functions = hashMapOf<String, String>()
        val capabilities = hashSetOf<Int>()
        for (type in renderer) {
            val simpleName = type.name.substringAfterLast('/')
            val stateManager = simpleName.substringBefore('$') == STATE_MANAGER
            for (method in type.methods) for (insn in method.instructions) {
                if (stateManager) insn.intConstant()?.let(capabilities::add)
                val called = (insn as? MethodInsnNode)?.let(::functionOf) ?: continue
                val wrapper = if (simpleName == STATE_MANAGER) "$simpleName.${method.name}" else simpleName.substringBefore('$')
                functions[called] = listOfNotNull(functions[called], wrapper).minWith(compareBy({ !it.startsWith(STATE_MANAGER) }, { it.length }, { it }))
            }
        }
        return Wrappers(functions, capabilities, renderer.any { it.name.endsWith("/GpuDevice") })
    }

    fun find(type: ClassNode, wrappers: Wrappers, lines: Int): List<CodeFinding> {
        if (extendsRenderer(type)) return emptyList()
        val findings = mutableListOf<CodeFinding>()
        for (method in type.methods) method.forEachWithLine { _, insn, line ->
            val called = (insn as? MethodInsnNode)?.let(::functionOf)
            if (called == null || called !in wrappers.functions || line > lines) return@forEachWithLine
            if (called.startsWith("vk") && !vulkanRendering.matches(called)) return@forEachWithLine
            if (called in capabilityCalls && insn.previous?.intConstant() !in wrappers.capabilities) return@forEachWithLine
            findings += CodeFinding(
                QualityRules.RAW_GRAPHICS_CALL,
                line,
                "${insn.owner.substringAfterLast('/')}.${insn.name} goes around Minecraft's renderer, which can do this itself.",
                fix(wrappers.functions.getValue(called), wrappers.hasDevice),
            )
        }
        return findings
    }

    private fun fix(wrapper: String, hasDevice: Boolean): String = when {
        !hasDevice -> "Use $wrapper."
        wrapper.startsWith(STATE_MANAGER) -> "Use RenderSystem.getDevice() and its command encoder, or $wrapper in code that only runs on OpenGL."
        else -> "Use RenderSystem.getDevice() and its command encoder."
    }

    private fun functionOf(insn: MethodInsnNode): String? {
        if (!insn.owner.startsWith("org/lwjgl/opengl/") && !insn.owner.startsWith("org/lwjgl/vulkan/")) return null
        return function.matchEntire(insn.name)?.groupValues?.get(1)
    }

    private fun extendsRenderer(type: ClassNode): Boolean {
        val mixin = type.invisibleAnnotations.orEmpty().firstOrNull { it.desc == MIXIN } ?: return false
        val targets = targets(mixin)
        return targets.isNotEmpty() && targets.all(::isRenderer)
    }

    private fun targets(mixin: AnnotationNode): List<String> = mixin.values.orEmpty().filterIsInstance<List<*>>().flatten().mapNotNull {
        when (it) {
            is Type -> it.internalName
            is String -> it.replace('.', '/')
            else -> null
        }
    }
}
