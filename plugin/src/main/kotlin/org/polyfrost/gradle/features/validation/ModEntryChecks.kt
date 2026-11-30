package org.polyfrost.gradle.features.validation

import java.io.File
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.work.DisableCachingByDefault
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Opcodes

object ModEntryChecks {
    val annotations: Map<String, String> = mapOf(
        "neoforge" to "Lnet/neoforged/fml/common/Mod;",
        "forge" to "Lnet/minecraftforge/fml/common/Mod;",
    )

    data class Entry(val className: String, val modId: String?)

    fun entries(roots: Iterable<File>, descriptor: String): List<Entry> {
        val found = mutableListOf<Entry>()
        roots.filter(File::isDirectory).forEach { root ->
            root.walkTopDown().filter { it.isFile && it.extension == "class" }.sortedBy { it.path }.forEach { file ->
                val reader = ClassReader(file.readBytes())
                reader.accept(Visitor(descriptor, found), ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
            }
        }
        return found
    }

    fun check(entries: List<Entry>, modId: String, loader: String): List<Problem> {
        val annotation = annotations[loader]?.removePrefix("L")?.removeSuffix(";")?.replace('/', '.') ?: return emptyList()
        if (entries.any { it.modId == modId }) return emptyList()
        val others = entries.mapNotNull { entry -> entry.modId?.let { "${entry.className.replace('/', '.')} (\"$it\")" } }
        val message = if (others.isEmpty()) {
            "No class is annotated @${annotation.substringAfterLast('.')}(\"$modId\"), so $loader never constructs this mod."
        } else {
            "No class is annotated @${annotation.substringAfterLast('.')}(\"$modId\"); found only ${others.joinToString()}."
        }
        return listOf(Problem(ValidationRules.modEntry, "src/main", null, message))
    }

    private class Visitor(private val descriptor: String, private val found: MutableList<Entry>) : ClassVisitor(Opcodes.ASM9) {
        private var name = ""

        override fun visit(version: Int, access: Int, name: String, signature: String?, superName: String?, interfaces: Array<out String>?) {
            this.name = name
        }

        override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
            if (descriptor != this.descriptor) return null
            val index = found.size
            found += Entry(name, null)
            return object : AnnotationVisitor(Opcodes.ASM9) {
                override fun visit(name: String?, value: Any?) {
                    if (name == "value" && value is String) found[index] = found[index].copy(modId = value)
                }
            }
        }
    }
}

@DisableCachingByDefault(because = "It is quick to rerun.")
abstract class ValidateModEntry : ValidationTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:Input
    abstract val modId: Property<String>

    @get:Input
    abstract val loader: Property<String>

    override fun problems(): List<Problem> {
        val descriptor = ModEntryChecks.annotations[loader.get()] ?: return emptyList()
        return ModEntryChecks.check(ModEntryChecks.entries(classes.files, descriptor), modId.get(), loader.get())
    }
}
