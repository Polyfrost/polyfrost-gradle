package org.polyfrost.gradle.features.validation

import java.io.InputStream
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TypeInsnNode

/**
 * Looks up what injectors name in the classes this version compiles against.
 *
 * MixinTest cannot see these: it does not load the classes of mods that are only on the compile classpath, and an
 * injector with `require = 0` passes when it matches nothing.
 */
object MixinTargetChecks {
    private const val MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;"
    private val injectorPackages = listOf("Lorg/spongepowered/asm/mixin/injection/", "Lcom/llamalad7/mixinextras/injector/")
    private val gamePackages = listOf("net/minecraft/", "com/mojang/")

    private class Member(val owner: String?, val name: String?, val desc: String?, val single: Boolean) {
        fun matches(owner: String, name: String, desc: String): Boolean =
            (this.owner == null || this.owner == owner) && (this.name == null || this.name == name) && (this.desc == null || this.desc == desc)
    }

    fun check(index: ClassIndex, open: (String) -> InputStream?): List<Problem> {
        val found = hashMapOf<String, ClassNode?>()
        fun find(name: String): ClassNode? = found.getOrPut(name) {
            open("$name.class")?.use { stream -> ClassNode().also { ClassReader(stream).accept(it, ClassReader.SKIP_FRAMES) } }
        }
        return index.mixinNodes.flatMap { check(it, index.mixins.getValue(it.name), ::find) }
    }

    private fun check(mixin: ClassNode, source: String, find: (String) -> ClassNode?): List<Problem> {
        val annotation = mixin.invisibleAnnotations.orEmpty().first { it.desc == MIXIN }
        val names = annotation.list("value").map { (it as Type).internalName } + annotation.list("targets").map { (it as String).replace('.', '/') }
        val targets = names.mapNotNull(find)
        val problems = mutableListOf<Problem>()
        for (method in mixin.methods) {
            val line = method.instructions.firstNotNullOfOrNull { (it as? LineNumberNode)?.line }
            for (injector in method.visibleAnnotations.orEmpty()) {
                if (injectorPackages.none(injector.desc::startsWith) || injector.value("expect") == 0) continue
                val label = "@${simple(injector.desc).removeSuffix(";")} ${method.name}"
                val misses = targets.mapNotNull { target ->
                    val miss = miss(injector, target)
                    ambiguous(injector, target).forEach { problems += Problem(ValidationRules.mixinAmbiguousTarget, source, line, "$label $it") }
                    miss
                }
                // an injector may be meant for only one of the targets, and that one may be a class that is not on the classpath
                if (misses.isEmpty() || misses.size < names.size) continue
                problems += Problem(ValidationRules.mixinTarget, source, line, "$label ${misses.singleOrNull() ?: "matches nothing in any of its ${misses.size} targets"}.")
            }
        }
        return problems
    }

    /**
     * Returns why [injector] matches nothing in [target], or null when it matches or this check cannot tell.
     */
    private fun miss(injector: AnnotationNode, target: ClassNode): String? {
        val selectors = injector.list("method").map { it as String }
        val members = selectors.map { member(it) ?: return null }
        if (members.isEmpty()) return null
        val matched = members.flatMap { select(it, target) }
        if (matched.isEmpty()) {
            // another mod's mixin may add the method: MixinTest covers required injectors into the game, and the rest is a guess by name
            val required = injector.value("require") != 0 && gamePackages.any(target.name::startsWith)
            if (required || members.any { addedByMixin(it.name.orEmpty()) }) return null
            return "matches no method in ${simple(target.name)}: ${selectors.joinToString()}"
        }
        val points = injector.list("at").filterIsInstance<AnnotationNode>()
        if (points.isEmpty() || points.any { point -> matched.any { finds(point, it) } }) return null
        return "finds no ${points.joinToString { "${it.value("value")} ${it.value("target")}" }} in ${simple(target.name)}.${matched.joinToString { it.name }}"
    }

    private fun ambiguous(injector: AnnotationNode, target: ClassNode): List<String> = injector.list("method").mapNotNull { selector ->
        val member = member(selector as String)?.takeIf { it.single && it.desc == null } ?: return@mapNotNull null
        val chosen = select(member, target).firstOrNull() ?: return@mapNotNull null
        val missed = target.methods.filter { it !== chosen && member.matches(target.name, it.name, it.desc) && !calls(it, target, chosen) }
        if (missed.isEmpty()) return@mapNotNull null
        "names \"$selector\", so Mixin only takes ${chosen.name}${chosen.desc} in ${simple(target.name)} and skips ${missed.joinToString { it.name + it.desc }}."
    }

    private fun calls(method: MethodNode, owner: ClassNode, called: MethodNode): Boolean =
        method.instructions.any { it is MethodInsnNode && it.owner == owner.name && it.name == called.name && it.desc == called.desc }

    private fun select(member: Member, target: ClassNode): List<MethodNode> {
        val found = target.methods.filter { member.matches(target.name, it.name, it.desc) }
        return if (member.single) found.take(1) else found
    }

    // shortcut: goes by the names mixins usually give added methods, check @Dynamic once every such injector has it
    private fun addedByMixin(name: String): Boolean = ('$' in name && !name.startsWith("lambda$")) || '_' in name

    /**
     * Returns whether [point] can match in [method]. Points that it does not understand always can. A slice only
     * narrows the search, so the ordinal is an upper bound with one.
     */
    private fun finds(point: AnnotationNode, method: MethodNode): Boolean {
        val target = point.value("target") as? String ?: return true
        val opcode = point.value("opcode") as? Int ?: -1
        val member = member(target) ?: return true
        val created = target.substringAfterLast(')').removePrefix("L").removeSuffix(";").replace('.', '/')
        val count = when (point.value("value")) {
            "INVOKE", "INVOKE_ASSIGN", "INVOKE_STRING" -> method.instructions.count { it is MethodInsnNode && member.matches(it.owner, it.name, it.desc) }
            "FIELD" -> method.instructions.count { it is FieldInsnNode && (opcode == -1 || it.opcode == opcode) && member.matches(it.owner, it.name, it.desc) }
            "NEW" -> method.instructions.count { it is TypeInsnNode && it.opcode == Opcodes.NEW && it.desc == created }
            else -> return true
        }
        return count > maxOf(point.value("ordinal") as? Int ?: 0, 0)
    }

    /**
     * Parses a Mixin target selector, or returns null for the forms this check does not understand: regular
     * expressions, dynamic selectors, lambda selectors and counted quantifiers.
     */
    private fun member(selector: String): Member? {
        val text = selector.filterNot(Char::isWhitespace)
        if (text.startsWith("/") || text.startsWith("@") || "->" in text || '{' in text || '=' in text) return null
        val split = text.indexOfFirst { it == '(' || it == ':' }
        val desc = if (split < 0) null else text.substring(split).removePrefix(":")
        var name = if (split < 0) text else text.substring(0, split)
        val single = !name.endsWith("*") && !name.endsWith("+")
        name = name.trimEnd('*', '+')
        val owner = when {
            '.' in name -> name.substringBeforeLast('.').replace('.', '/')
            ';' in name && name.startsWith("L") -> name.substringBefore(';').drop(1).replace('.', '/')
            else -> null
        }
        if (owner != null) name = name.substringAfterLast(if ('.' in name) '.' else ';')
        return Member(owner?.removePrefix("L")?.removeSuffix(";"), name.ifEmpty { null }, desc, single)
    }

    private fun simple(name: String): String = name.substringAfterLast('/').replace('$', '.')

    private fun AnnotationNode.value(key: String): Any? = values.orEmpty().chunked(2).firstOrNull { it[0] == key }?.get(1)

    private fun AnnotationNode.list(key: String): List<Any?> = when (val value = value(key)) {
        null -> emptyList()
        is List<*> -> value
        else -> listOf(value)
    }
}
