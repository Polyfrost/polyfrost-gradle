package org.polyfrost.gradle.features.loader

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.gradle.api.GradleException
import org.polyfrost.gradle.ModLoader

data class ModsTomlOptions(
    val loader: ModLoader,
    val loaderVersion: String,
    val minecraftRange: String,
    val kotlinForForge: String? = null,
    val accessTransformer: Boolean = false,
)

object ModsToml {
    const val NEOFORGE_FILE = "META-INF/neoforge.mods.toml"
    const val FORGE_FILE = "META-INF/mods.toml"
    const val RULE = "loader.mods-toml"

    private val bareKey = Regex("[A-Za-z0-9_-]+")

    private val fabricOnly = setOf("fabricloader", "fabric", "java", "minecraft", "quilt_loader", "quilted_fabric_api")

    fun fileName(loader: ModLoader): String = if (loader == ModLoader.FORGE) FORGE_FILE else NEOFORGE_FILE

    fun isFabricOnlyDependency(id: String): Boolean =
        id in fabricOnly || id.startsWith("fabric-") || id.startsWith("osl") || id.startsWith("quilt")

    fun mixinConfigs(modJson: String): List<String> = parse(modJson).getAsJsonArray("mixins")?.mapNotNull(::mixinName).orEmpty()

    fun generate(modJson: String, options: ModsTomlOptions): String {
        val root = parse(modJson)
        val forge = options.loader == ModLoader.FORGE
        val id = string(root, "id") ?: fail("fabric.mod.json has no \"id\"")
        val clientOnly = string(root, "environment") == "client"
        val license = license(root) ?: fail("fabric.mod.json has no \"license\", and ${options.loader.displayName} needs one. Add \"license\": \"<SPDX id>\".")
        val contact = root.getAsJsonObject("contact")
        val side = if (clientOnly) "CLIENT" else "BOTH"

        val out = StringBuilder()
        if (options.kotlinForForge != null) {
            out.entry("modLoader", "kotlinforforge")
            out.entry("loaderVersion", "[${major(options.kotlinForForge)},)")
        } else {
            out.entry("modLoader", "javafml")
            out.entry("loaderVersion", if (forge) "[${major(options.loaderVersion)},)" else "[1,)")
        }
        out.entry("license", license)
        contact?.let { string(it, "issues") }?.let { out.entry("issueTrackerURL", it) }
        if (forge && clientOnly) out.append("clientSideOnly = true\n")

        out.append("\n[[mods]]\n")
        out.entry("modId", id)
        out.entry("version", string(root, "version") ?: fail("fabric.mod.json has no \"version\""))
        out.entry("displayName", string(root, "name") ?: id)
        string(root, "description")?.let { out.entry("description", it) }
        people(root.get("authors"))?.let { out.entry("authors", it) }
        people(root.get("contributors"))?.let { out.entry("credits", it) }
        icon(root.get("icon"))?.let { out.entry("logoFile", it) }
        (contact?.let { string(it, "homepage") } ?: contact?.let { string(it, "sources") })?.let { out.entry("displayURL", it) }
        if (forge && clientOnly) out.entry("displayTest", "IGNORE_ALL_VERSION")

        if (!forge) {
            mixinConfigs(modJson).forEach { out.append("\n[[mixins]]\n").entry("config", it) }
            if (options.accessTransformer) out.append("\n[[accessTransformers]]\n").entry("file", AccessTransformers.PATH)
        }

        val deps = buildList {
            add(Dependency(options.loader.id, Kind.REQUIRED, "[${options.loaderVersion},)"))
            add(Dependency("minecraft", Kind.REQUIRED, options.minecraftRange))
            options.kotlinForForge?.let { add(Dependency("kotlinforforge", Kind.REQUIRED, "[$it,)")) }
            addAll(dependencies(root, "depends", Kind.REQUIRED))
            addAll(dependencies(root, "recommends", Kind.OPTIONAL))
            addAll(dependencies(root, "suggests", Kind.OPTIONAL))
            if (!forge) {
                addAll(dependencies(root, "breaks", Kind.INCOMPATIBLE))
                addAll(dependencies(root, "conflicts", Kind.DISCOURAGED))
            }
        }.distinctBy { it.modId }
        deps.forEach { dependency ->
            out.append("\n[[dependencies.${key(id)}]]\n")
            out.entry("modId", dependency.modId)
            if (forge) {
                out.append("mandatory = ${dependency.kind == Kind.REQUIRED}\n")
            } else {
                out.entry("type", dependency.kind.neoforge)
            }
            out.entry("versionRange", dependency.range)
            out.entry("ordering", "NONE")
            out.entry("side", side)
        }

        val properties = customEntrypoints(root)
        if (properties.isNotEmpty()) {
            out.append("\n[modproperties.${key(id)}]\n")
            properties.forEach { (name, classes) ->
                out.append(key(name)).append(" = ")
                if (classes.size == 1) out.append(quote(classes.single())) else out.append(classes.joinToString(", ", "[", "]", transform = ::quote))
                out.append('\n')
            }
        }
        return out.toString()
    }

    private enum class Kind(val neoforge: String) {
        REQUIRED("required"),
        OPTIONAL("optional"),
        INCOMPATIBLE("incompatible"),
        DISCOURAGED("discouraged"),
    }

    private data class Dependency(val modId: String, val kind: Kind, val range: String)

    private fun dependencies(root: JsonObject, field: String, kind: Kind): List<Dependency> {
        val table = root.getAsJsonObject(field) ?: return emptyList()
        return table.entrySet().filterNot { isFabricOnlyDependency(it.key) }.map { (modId, value) ->
            val predicates = when {
                value.isJsonArray -> value.asJsonArray.mapNotNull { if (it.isJsonPrimitive) it.asString else null }
                value.isJsonPrimitive -> listOf(value.asString)
                else -> emptyList()
            }
            val range = MavenRanges.fromFabric(predicates)
                ?: fail("fabric.mod.json $field.$modId = $value has no Maven range form. Write it as \">=<version>\", \"<version>\", \"~<version>\" or \"*\".")
            Dependency(modId, kind, range)
        }
    }

    private fun customEntrypoints(root: JsonObject): Map<String, List<String>> {
        val entrypoints = root.getAsJsonObject("entrypoints") ?: return emptyMap()
        return entrypoints.entrySet()
            .filter { ':' in it.key && it.value.isJsonArray }
            .associate { (name, value) -> name to value.asJsonArray.mapNotNull(::entrypointClass) }
            .filterValues(List<String>::isNotEmpty)
    }

    private fun entrypointClass(entry: JsonElement): String? = when {
        entry.isJsonPrimitive -> entry.asString
        entry.isJsonObject -> entry.asJsonObject.get("value")?.takeIf(JsonElement::isJsonPrimitive)?.asString
        else -> null
    }

    private fun mixinName(entry: JsonElement): String? = when {
        entry.isJsonPrimitive -> entry.asString
        entry.isJsonObject -> entry.asJsonObject.get("config")?.takeIf(JsonElement::isJsonPrimitive)?.asString
        else -> null
    }

    private fun license(root: JsonObject): String? {
        val value = root.get("license") ?: return null
        return when {
            value.isJsonPrimitive -> value.asString
            value.isJsonArray -> value.asJsonArray.mapNotNull { if (it.isJsonPrimitive) it.asString else null }.joinToString(", ")
            else -> null
        }?.takeIf(String::isNotBlank)
    }

    private fun people(value: JsonElement?): String? {
        val array = value as? JsonArray ?: return null
        val names = array.mapNotNull {
            when {
                it.isJsonPrimitive -> it.asString
                it.isJsonObject -> it.asJsonObject.get("name")?.takeIf(JsonElement::isJsonPrimitive)?.asString
                else -> null
            }
        }
        return names.joinToString(", ").takeIf(String::isNotEmpty)
    }

    private fun icon(value: JsonElement?): String? = when {
        value == null -> null
        value.isJsonPrimitive -> value.asString
        value.isJsonObject -> value.asJsonObject.entrySet().maxByOrNull { it.key.toIntOrNull() ?: 0 }?.value?.takeIf(JsonElement::isJsonPrimitive)?.asString
        else -> null
    }

    private fun string(root: JsonObject, name: String): String? =
        root.get(name)?.takeIf(JsonElement::isJsonPrimitive)?.asString

    private fun major(version: String): String = version.substringBefore('.')

    private fun parse(text: String): JsonObject =
        runCatching { JsonParser.parseString(text) }.getOrNull() as? JsonObject
            ?: fail("fabric.mod.json is not a JSON object")

    private fun fail(message: String): Nothing = throw GradleException("[polyfrost:$RULE] $message")

    private fun key(name: String): String = if (bareKey.matches(name)) name else quote(name)

    private fun StringBuilder.entry(name: String, value: String): StringBuilder = append(name).append(" = ").append(quote(value)).append('\n')

    private fun quote(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }
}
