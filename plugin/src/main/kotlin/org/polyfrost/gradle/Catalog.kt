package org.polyfrost.gradle

import dev.kikugie.stonecutter.data.deserialization.SCElement
import dev.kikugie.stonecutter.data.deserialization.SCList
import dev.kikugie.stonecutter.data.deserialization.SCMap
import dev.kikugie.stonecutter.data.deserialization.SCNull
import dev.kikugie.stonecutter.data.deserialization.SCPrimitive
import dev.kikugie.stonecutter.data.deserialization.TomlConverter
import java.io.File

class Catalog(
    private val global: Map<String, SCElement>,
    private val scoped: Map<String, Map<String, SCElement>>,
) {
    val scopes: Set<String> get() = scoped.keys

    fun scopedElement(key: String, vararg scopes: String): SCElement? =
        scopes.firstNotNullOfOrNull { scoped[it]?.get(key) }

    fun element(key: String, vararg scopes: String): SCElement? = scopedElement(key, *scopes) ?: global[key]

    fun string(key: String, vararg scopes: String): String? = element(key, *scopes)?.let(::scalarValue)

    fun list(key: String, vararg scopes: String): List<String>? = element(key, *scopes)?.let(::listValue)

    fun scopedString(key: String, vararg scopes: String): String? = scopedElement(key, *scopes)?.let(::scalarValue)

    fun scopedList(key: String, vararg scopes: String): List<String>? = scopedElement(key, *scopes)?.let(::listValue)

    companion object {
        private const val RESOURCE = "catalog.toml"

        val default: Catalog by lazy {
            val text = Catalog::class.java.getResourceAsStream(RESOURCE)
                ?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: error("The polyfrost-gradle jar is missing $RESOURCE. Rebuild or reinstall the plugin.")
            parse(text)
        }

        fun parse(text: String): Catalog {
            val root = TomlConverter.convert(text) as? SCMap
                ?: throw IllegalArgumentException("The catalog must be a TOML table at the top level.")
            val global = linkedMapOf<String, SCElement>()
            val scoped = linkedMapOf<String, Map<String, SCElement>>()
            for ((key, value) in root.entries) {
                if (value is SCMap && isScope(key)) {
                    scoped[key] = linkedMapOf<String, SCElement>().also { flatten("", value, it) }
                } else {
                    flatten("", mapOf(key to value), global)
                }
            }
            return Catalog(global, scoped)
        }

        fun read(file: File): Catalog? = if (file.isFile) parse(file.readText(Charsets.UTF_8)) else null

        fun isScope(key: String): Boolean = key.firstOrNull()?.isDigit() == true || ModLoader.fromId(key) != null

        fun scalarValue(element: SCElement): String? = when (element) {
            is SCNull -> null
            is SCPrimitive -> element.content.toString()
            is SCList -> element.joinToString(",") { scalarValue(it).orEmpty() }
            else -> element.toString()
        }

        fun listValue(element: SCElement): List<String> = when (element) {
            is SCList -> element.mapNotNull(::scalarValue)
            is SCNull -> emptyList()
            else -> scalarValue(element).orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
        }

        private fun flatten(prefix: String, map: Map<String, SCElement>, into: MutableMap<String, SCElement>) {
            for ((key, value) in map) {
                val path = if (prefix.isEmpty()) key else "$prefix.$key"
                if (value is SCMap) flatten(path, value, into) else into[path] = value
            }
        }
    }
}
