package org.polyfrost.gradle.features.validation

import java.io.File
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.tree.ClassNode

data class StringConstant(val value: String, val source: String, val line: Int?)

class ClassIndex(
    val classes: Set<String>,
    val mixins: Map<String, String>,
    val strings: List<StringConstant>,
    val droppedInitialisers: List<DroppedInitialiser>,
) {
    fun hasClass(binaryName: String): Boolean = binaryName.replace('.', '/') in classes
}

object ClassScanner {
    private const val API = Opcodes.ASM9
    private const val MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;"
    private const val KOTLIN_METADATA = "Lkotlin/Metadata;"
    private const val CONCAT_FACTORY = "java/lang/invoke/StringConcatFactory"
    private val propertyCalls = setOf(
        "java/lang/System.getProperty",
        "java/lang/System.setProperty",
        "java/lang/System.clearProperty",
        "java/lang/Boolean.getBoolean",
        "java/lang/Integer.getInteger",
        "java/lang/Long.getLong",
    )
    private val recipeSeparators = charArrayOf('\u0001', '\u0002')

    fun scan(roots: Iterable<File>): ClassIndex {
        val classes = linkedSetOf<String>()
        val mixins = linkedMapOf<String, String>()
        val strings = mutableListOf<StringConstant>()
        val dropped = mutableListOf<DroppedInitialiser>()
        for (root in roots) {
            if (!root.isDirectory) continue
            root.walkTopDown().filter { it.isFile && it.extension == "class" }.sortedBy { it.path }.forEach { file ->
                val visitor = Visitor(strings)
                val reader = ClassReader(file.readBytes())
                reader.accept(visitor, ClassReader.SKIP_FRAMES)
                val name = visitor.name ?: return@forEach
                classes += name
                if (!visitor.mixin) return@forEach
                mixins[name] = visitor.source()
                val node = ClassNode().also { reader.accept(it, ClassReader.SKIP_FRAMES) }
                MixinInitialiserChecks.dropped(node).forEach { (field, line) -> dropped += DroppedInitialiser(visitor.source(), field, line) }
            }
        }
        return ClassIndex(classes, mixins, strings, dropped)
    }

    private class Visitor(private val strings: MutableList<StringConstant>) : ClassVisitor(API) {
        var name: String? = null
        var mixin = false
        private var sourceFile: String? = null

        fun source(): String {
            val owner = name.orEmpty()
            val outer = owner.substringBefore('$')
            val file = sourceFile ?: "${outer.substringAfterLast('/')}.java"
            val pkg = owner.substringBeforeLast('/', "")
            return if (pkg.isEmpty()) file else "$pkg/$file"
        }

        fun add(value: String, line: Int?) {
            strings += StringConstant(value, source(), line)
        }

        override fun visit(version: Int, access: Int, name: String, signature: String?, superName: String?, interfaces: Array<out String>?) {
            this.name = name
        }

        override fun visitSource(source: String?, debug: String?) {
            sourceFile = source
        }

        override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
            if (descriptor == MIXIN) mixin = true
            if (descriptor == KOTLIN_METADATA) return null
            return Annotations(this, null)
        }

        override fun visitField(access: Int, name: String, descriptor: String, signature: String?, value: Any?): FieldVisitor {
            if (value is String) add(value, null)
            return object : FieldVisitor(API) {
                override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor = Annotations(this@Visitor, null)
            }
        }

        override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor =
            Methods(this)
    }

    private class Methods(private val owner: Visitor) : MethodVisitor(API) {
        private var line: Int? = null
        private val pushes = mutableListOf<Pair<String, Int?>?>()

        private fun flush() {
            pushes.forEach { pushed -> pushed?.let { (value, at) -> owner.add(value, at) } }
            pushes.clear()
        }

        override fun visitLineNumber(line: Int, start: Label) {
            this.line = line
        }

        override fun visitLdcInsn(value: Any?) {
            pushes += if (value is String) value to line else null
        }

        override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
            if ("$owner.$name" in propertyCalls) {
                val key = pushes.size - Type.getArgumentCount(descriptor)
                if (key >= 0) pushes[key] = null
            }
            flush()
        }

        override fun visitInsn(opcode: Int) {
            if (opcode in Opcodes.ACONST_NULL..Opcodes.DCONST_1) pushes += null else flush()
        }

        override fun visitIntInsn(opcode: Int, operand: Int) {
            if (opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH) pushes += null else flush()
        }

        override fun visitVarInsn(opcode: Int, varIndex: Int) {
            if (opcode in Opcodes.ILOAD..Opcodes.ALOAD) pushes += null else flush()
        }

        override fun visitTypeInsn(opcode: Int, type: String) = flush()

        override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) {
            if (opcode == Opcodes.GETSTATIC) pushes += null else flush()
        }

        override fun visitJumpInsn(opcode: Int, label: Label) = flush()

        override fun visitIincInsn(varIndex: Int, increment: Int) = flush()

        override fun visitTableSwitchInsn(min: Int, max: Int, dflt: Label, vararg labels: Label) = flush()

        override fun visitLookupSwitchInsn(dflt: Label, keys: IntArray, labels: Array<out Label>) = flush()

        override fun visitMultiANewArrayInsn(descriptor: String, numDimensions: Int) = flush()

        override fun visitEnd() = flush()

        override fun visitInvokeDynamicInsn(name: String, descriptor: String, handle: Handle, vararg arguments: Any?) {
            flush()
            if (handle.owner != CONCAT_FACTORY) return
            arguments.filterIsInstance<String>().forEach { recipe ->
                recipe.split(*recipeSeparators).filter(String::isNotEmpty).forEach { owner.add(it, line) }
            }
        }

        override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor = Annotations(owner, line)

        override fun visitParameterAnnotation(parameter: Int, descriptor: String, visible: Boolean): AnnotationVisitor = Annotations(owner, line)

        override fun visitAnnotationDefault(): AnnotationVisitor = Annotations(owner, line)
    }

    private class Annotations(private val owner: Visitor, private val line: Int?) : AnnotationVisitor(API) {
        override fun visit(name: String?, value: Any?) {
            if (value is String) owner.add(value, line)
        }

        override fun visitAnnotation(name: String?, descriptor: String): AnnotationVisitor = this

        override fun visitArray(name: String?): AnnotationVisitor = this
    }
}
