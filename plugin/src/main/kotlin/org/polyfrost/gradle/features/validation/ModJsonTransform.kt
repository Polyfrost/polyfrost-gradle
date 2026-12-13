package org.polyfrost.gradle.features.validation

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.io.Serializable
import org.polyfrost.gradle.ModLoader

data class ModJsonEntrypoint(val name: String, val value: String, val adapter: String? = null) : Serializable

data class LoaderEntries(
    val mixins: List<String> = emptyList(),
    val depends: Map<String, String> = emptyMap(),
    val accessWidener: Boolean = false,
    val entrypoints: List<ModJsonEntrypoint> = emptyList(),
    val fields: List<String> = emptyList(),
)

data class ModJsonPlan(val keep: LoaderEntries, val remove: LoaderEntries) {
    val isEmpty: Boolean
        get() = keep == LoaderEntries() && remove == LoaderEntries()
}

object ModJsonTransform {
    val loaders: Set<String> = ModLoader.ids.toSet()

    private const val DEFAULT_ADAPTER = "default"
    private const val ACCESS_WIDENER = "accessWidener"
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun plan(loader: String, entries: Map<String, LoaderEntries>): ModJsonPlan {
        val keep = entries[loader] ?: LoaderEntries()
        val ownedPaths = ownedPaths(keep)
        val others = entries.filterKeys { it != loader }.values
        fun fieldKept(path: String) = keep.fields.any { overlaps(it, path) }
        val removedFields = others.flatMap { it.fields }.distinct().filter { field ->
            keep.fields.none { overlaps(it, field) } && ownedPaths.none { field == it || field.startsWith("$it.") }
        }
        val remove = LoaderEntries(
            mixins = if (fieldKept("mixins")) emptyList() else others.flatMap { it.mixins }.distinct() - keep.mixins.toSet(),
            depends = (others.flatMap { it.depends.entries }.associate { it.key to it.value } - keep.depends.keys)
                .filterKeys { !fieldKept("depends.$it") },
            accessWidener = ACCESS_WIDENER in removedFields ||
                others.any { it.accessWidener } && !keep.accessWidener && !fieldKept(ACCESS_WIDENER),
            entrypoints = others.flatMap { it.entrypoints }
                .filter { other -> keep.entrypoints.none { it.sameAs(other) } && !fieldKept("entrypoints.${other.name}") }
                .distinct(),
            fields = removedFields,
        )
        return ModJsonPlan(keep, remove)
    }

    fun apply(text: String, plan: ModJsonPlan): String {
        if (plan.isEmpty) return text
        val root = JsonParser.parseString(text) as? JsonObject ?: return text
        var changed = false

        plan.remove.fields.forEach { if (removeField(root, it)) changed = true }

        val mixins = root.getAsJsonArray("mixins") ?: JsonArray()
        val kept = JsonArray()
        mixins.forEach { entry ->
            if (mixinName(entry) in plan.remove.mixins) changed = true else kept.add(entry)
        }
        val present = kept.mapNotNull(::mixinName).toSet()
        plan.keep.mixins.filter { it !in present }.forEach {
            kept.add(JsonPrimitive(it))
            changed = true
        }
        if (root.has("mixins") || kept.size() > 0) root.add("mixins", kept)

        val depends = root.getAsJsonObject("depends") ?: JsonObject()
        plan.remove.depends.keys.forEach { if (depends.remove(it) != null) changed = true }
        plan.keep.depends.forEach { (key, version) ->
            if (!depends.has(key)) {
                depends.addProperty(key, version)
                changed = true
            }
        }
        if (root.has("depends") || depends.size() > 0) root.add("depends", depends)

        if (plan.remove.accessWidener && root.remove(ACCESS_WIDENER) != null) changed = true

        if (entrypoints(root, plan)) changed = true

        return if (changed) gson.toJson(root) + "\n" else text
    }

    private fun entrypoints(root: JsonObject, plan: ModJsonPlan): Boolean {
        if (plan.keep.entrypoints.isEmpty() && plan.remove.entrypoints.isEmpty()) return false
        val entrypoints = root.getAsJsonObject("entrypoints") ?: JsonObject()
        var changed = false
        plan.remove.entrypoints.forEach { removed ->
            val list = entrypoints.getAsJsonArray(removed.name) ?: return@forEach
            val kept = JsonArray()
            list.forEach { entry -> if (entrypointValue(entry) == removed.value) changed = true else kept.add(entry) }
            if (kept.size() == 0) entrypoints.remove(removed.name) else entrypoints.add(removed.name, kept)
        }
        plan.keep.entrypoints.forEach { added ->
            val list = entrypoints.getAsJsonArray(added.name) ?: JsonArray().also { entrypoints.add(added.name, it) }
            val index = list.indexOfFirst { entrypointValue(it) == added.value }
            when {
                index < 0 -> {
                    list.add(entrypointJson(added))
                    changed = true
                }
                entrypointAdapter(list[index]) != added.adapter?.takeIf { it != DEFAULT_ADAPTER } -> {
                    list[index] = entrypointJson(added)
                    changed = true
                }
            }
        }
        if (root.has("entrypoints") || entrypoints.size() > 0) root.add("entrypoints", entrypoints)
        return changed
    }

    private fun removeField(root: JsonObject, path: String): Boolean {
        val parts = path.split('.')
        val parents = mutableListOf(root)
        for (part in parts.dropLast(1)) {
            parents += parents.last().get(part) as? JsonObject ?: return false
        }
        if (parents.last().remove(parts.last()) == null) return false
        for (i in parents.lastIndex downTo 1) {
            if (parents[i].size() > 0) break
            parents[i - 1].remove(parts[i - 1])
        }
        return true
    }

    private fun entrypointJson(entrypoint: ModJsonEntrypoint) = entrypoint.adapter?.let { adapter ->
        JsonObject().apply {
            addProperty("adapter", adapter)
            addProperty("value", entrypoint.value)
        }
    } ?: JsonPrimitive(entrypoint.value)

    private fun entrypointValue(entry: Any): String? = when {
        entry is JsonPrimitive && entry.isString -> entry.asString
        entry is JsonObject -> entry.get("value")?.takeIf { it.isJsonPrimitive }?.asString
        else -> null
    }

    private fun entrypointAdapter(entry: Any): String? =
        (entry as? JsonObject)?.get("adapter")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it != DEFAULT_ADAPTER }

    private fun ownedPaths(entries: LoaderEntries): List<String> =
        listOfNotNull("mixins".takeIf { entries.mixins.isNotEmpty() }, ACCESS_WIDENER.takeIf { entries.accessWidener }) +
            entries.depends.keys.map { "depends.$it" } +
            entries.entrypoints.map { "entrypoints.${it.name}" }

    private fun overlaps(a: String, b: String) = a == b || a.startsWith("$b.") || b.startsWith("$a.")

    private fun ModJsonEntrypoint.sameAs(other: ModJsonEntrypoint) = name == other.name && value == other.value

    fun excludedFiles(modJsonText: String, plan: ModJsonPlan): Set<String> {
        val files = plan.remove.mixins.toMutableSet()
        if (plan.remove.accessWidener) {
            val root = runCatching { JsonParser.parseString(modJsonText) as? JsonObject }.getOrNull()
            root?.get(ACCESS_WIDENER)?.takeIf { it.isJsonPrimitive }?.asString?.let(files::add)
        }
        return files
    }

    fun loaderError(names: Set<String>): String? {
        val unknown = names - loaders
        if (unknown.isEmpty()) return null
        val list = unknown.sorted().joinToString { "onlyOn(\"$it\")" }
        return "polyfrost { modJson { $list } } names a loader that polyfrost-gradle does not build for. ${ValidationRules.modJsonLoader.fix}"
    }

    fun overlapError(entries: Map<String, LoaderEntries>): String? {
        val clashes = entries.flatMap { (fieldLoader, owner) ->
            owner.fields.flatMap { field ->
                entries.filterKeys { it != fieldLoader }.flatMap { (other, otherEntries) ->
                    val typed = ownedPaths(otherEntries).filter { overlaps(it, field) }.map { "$it on $other" }
                    val raw = otherEntries.fields.filter { it != field && overlaps(it, field) }.map { "field(\"$it\") on $other" }
                    (typed + raw).map { "onlyOn(\"$fieldLoader\") { field(\"$field\") } and $it" }
                }
            }
        }.distinct()
        if (clashes.isEmpty()) return null
        return "polyfrost { modJson { } } gives one part of fabric.mod.json to two loaders: ${clashes.joinToString("; ")}. " +
            "A field() path can't contain or sit inside another loader's field() path, " +
            "or equal, contain or sit inside another loader's mixin, depends, entrypoint or accessWidener entry. " +
            "Move the shared part out of field(), or declare it with the same kind of entry on each loader."
    }

    fun encode(plan: ModJsonPlan): String = gson.toJson(plan)

    fun decode(text: String): ModJsonPlan = gson.fromJson(text, ModJsonPlan::class.java)

    private fun mixinName(entry: Any): String? = when {
        entry is JsonPrimitive && entry.isString -> entry.asString
        entry is JsonObject -> entry.get("config")?.takeIf { it.isJsonPrimitive }?.asString
        else -> null
    }
}
