package org.polyfrost.gradle.features.validation

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode

object MixinInitialiserChecks {
    /**
     * Returns the field assignments in the constructor of [mixin] that Mixin does not copy into the target class.
     *
     * Mirrors how Mixin 0.8 finds initialisers: it reads the first constructor that has line numbers and treats
     * every instruction whose line lies between the superclass constructor call and the final return as
     * constructor code.
     */
    fun dropped(mixin: ClassNode): List<Pair<String, Int?>> {
        val ctor = mixin.methods.firstOrNull { method ->
            method.name == "<init>" && method.instructions.any { it is LineNumberNode }
        } ?: return emptyList()
        val insns = ctor.instructions.toArray()
        var line = 0
        var start = 0
        var end = 0
        var delegate = -1
        var lineValid = false
        for ((i, insn) in insns.withIndex()) {
            when {
                insn is LineNumberNode -> {
                    line = insn.line
                    lineValid = true
                }
                insn is MethodInsnNode -> if (insn.opcode == Opcodes.INVOKESPECIAL && insn.name == "<init>" && delegate == -1) {
                    delegate = i
                    start = line
                }
                insn.opcode == Opcodes.PUTFIELD -> lineValid = false
                insn.opcode == Opcodes.RETURN -> end = if (lineValid) line else start
            }
        }
        if (delegate == -1) return emptyList()
        val valid = start != 0 && end != 0 && end >= start
        val gathered = hashSetOf<AbstractInsnNode>()
        var gather = false
        for (i in delegate until insns.size) {
            val insn = insns[i]
            if (insn is LineNumberNode) {
                gather = if (insn.line == end && insns.getOrNull(i + 1)?.opcode != Opcodes.RETURN) true else insn.line < start || insn.line > end
            } else if (gather && valid) {
                gathered += insn
            }
        }
        val dropped = mutableListOf<Pair<String, Int?>>()
        var firstLine: Int? = null
        for (i in delegate + 1 until insns.size) {
            val insn = insns[i]
            if (insn is LineNumberNode && firstLine == null) firstLine = insn.line
            if (insn !is FieldInsnNode || insn.opcode != Opcodes.PUTFIELD) continue
            if (insn.owner == mixin.name && insn !in gathered) dropped += insn.name to firstLine
            firstLine = null
        }
        return dropped
    }

    fun check(index: ClassIndex): List<Problem> = index.mixinNodes.flatMap { mixin ->
        dropped(mixin).map { (field, line) ->
            Problem(
                ValidationRules.mixinInitialiser,
                index.mixins.getValue(mixin.name),
                line,
                "Mixin does not copy the initialiser of $field into the target class, because its line numbers make it look like constructor code.",
            )
        }
    }
}
