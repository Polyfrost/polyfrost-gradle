package org.polyfrost.gradle.features.validation

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import org.polyfrost.gradle.ModLoader

data class LoaderEntries(
    val mixins: List<String> = emptyList(),
    val depends: Map<String, String> = emptyMap(),
    val accessWidener: Boolean = false,
)

data class ModJsonPlan(val keep: LoaderEntries, val remove: LoaderEntries) {
    val isEmpty: Boolean
        get() = keep == LoaderEntries() && remove == LoaderEntries()
}

object ModJsonTransform {
    val loaders: Set<String> = ModLoader.ids.toSet()

    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun plan(loader: String, entries: Map<String, LoaderEntries>): ModJsonPlan {
        val keep = entries[loader] ?: LoaderEntries()
        val others = entries.filterKeys { it != loader }.values
        val remove = LoaderEntries(
            mixins = others.flatMap { it.mixins }.distinct() - keep.mixins.toSet(),
            depends = others.flatMap { it.depends.entries }.associate { it.key to it.value } - keep.depends.keys,
            accessWidener = others.any { it.accessWidener } && !keep.accessWidener,
        )
        return ModJsonPlan(keep, remove)
    }

    fun apply(text: String, plan: ModJsonPlan): String {
        if (plan.isEmpty) return text
        val root = JsonParser.parseString(text) as? JsonObject ?: return text
        var changed = false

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

        if (plan.remove.accessWidener && root.remove("accessWidener") != null) changed = true

        return if (changed) gson.toJson(root) + "\n" else text
    }

    fun excludedFiles(modJsonText: String, plan: ModJsonPlan): Set<String> {
        val files = plan.remove.mixins.toMutableSet()
        if (plan.remove.accessWidener) {
            val root = runCatching { JsonParser.parseString(modJsonText) as? JsonObject }.getOrNull()
            root?.get("accessWidener")?.takeIf { it.isJsonPrimitive }?.asString?.let(files::add)
        }
        return files
    }

    fun loaderError(names: Set<String>): String? {
        val unknown = names - loaders
        if (unknown.isEmpty()) return null
        val list = unknown.sorted().joinToString { "onlyOn(\"$it\")" }
        return "polyfrost { modJson { $list } } names a loader that polyfrost-gradle does not build for. ${ValidationRules.modJsonLoader.fix}"
    }

    fun encode(plan: ModJsonPlan): String = gson.toJson(plan)

    fun decode(text: String): ModJsonPlan = gson.fromJson(text, ModJsonPlan::class.java)

    private fun mixinName(entry: Any): String? = when {
        entry is JsonPrimitive && entry.isString -> entry.asString
        entry is JsonObject -> entry.get("config")?.takeIf { it.isJsonPrimitive }?.asString
        else -> null
    }
}
