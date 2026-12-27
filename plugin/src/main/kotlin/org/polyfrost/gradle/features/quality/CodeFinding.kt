package org.polyfrost.gradle.features.quality

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.IntInsnNode
import org.objectweb.asm.tree.LdcInsnNode
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodNode

data class CodeFinding(val rule: String, val line: Int, val message: String, val fix: String)

internal fun AbstractInsnNode.intConstant(): Int? = when (this) {
    is IntInsnNode -> operand.takeIf { opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH }
    is LdcInsnNode -> cst as? Int
    else -> (opcode - Opcodes.ICONST_0).takeIf { opcode in Opcodes.ICONST_M1..Opcodes.ICONST_5 }
}

internal inline fun MethodNode.forEachWithLine(action: (Int, AbstractInsnNode, Int) -> Unit) {
    var line = 0
    instructions.forEachIndexed { index, insn -> if (insn is LineNumberNode) line = insn.line else action(index, insn, line) }
}
