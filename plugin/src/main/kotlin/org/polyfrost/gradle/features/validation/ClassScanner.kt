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

data class StringConstant(val value: String, val source: String, val line: Int?)

class ClassIndex(
    val classes: Set<String>,
    val mixins: Map<String, String>,
    val strings: List<StringConstant>,
) {
    fun hasClass(binaryName: String): Boolean = binaryName.replace('.', '/') in classes
}

object ClassScanner {
    private const val API = Opcodes.ASM9
    private const val MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;"
    private const val KOTLIN_METADATA = "Lkotlin/Metadata;"
    private const val CONCAT_FACTORY = "java/lang/invoke/StringConcatFactory"
    private val recipeSeparators = charArrayOf('\u0001', '\u0002')

    fun scan(roots: Iterable<File>): ClassIndex {
        val classes = linkedSetOf<String>()
        val mixins = linkedMapOf<String, String>()
        val strings = mutableListOf<StringConstant>()
        for (root in roots) {
            if (!root.isDirectory) continue
            root.walkTopDown().filter { it.isFile && it.extension == "class" }.sortedBy { it.path }.forEach { file ->
                val visitor = Visitor(strings)
                ClassReader(file.readBytes()).accept(visitor, ClassReader.SKIP_FRAMES)
                val name = visitor.name ?: return@forEach
                classes += name
                if (visitor.mixin) mixins[name] = visitor.source()
            }
        }
        return ClassIndex(classes, mixins, strings)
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

        override fun visitLineNumber(line: Int, start: Label) {
            this.line = line
        }

        override fun visitLdcInsn(value: Any?) {
            if (value is String) owner.add(value, line)
        }

        override fun visitInvokeDynamicInsn(name: String, descriptor: String, handle: Handle, vararg arguments: Any?) {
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
