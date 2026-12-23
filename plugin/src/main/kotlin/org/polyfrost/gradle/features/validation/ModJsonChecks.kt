package org.polyfrost.gradle.features.validation

import java.math.BigDecimal

class ModJsonInput(
    val file: String,
    val text: String,
    val modId: String,
    val modVersion: String,
    val resourceExists: (String) -> Boolean,
    val classExists: (String) -> Boolean,
    val compiled: Map<String, String>,
    val kotlin: Boolean = false,
    val advertised: List<String> = emptyList(),
)

object ModJsonChecks {
    const val ONECONFIG = "oneconfig"
    const val FABRIC_LOADER = "fabricloader"
    const val POLYCOMPOSE = "polycompose"
    const val FABRIC_LANGUAGE_KOTLIN = "fabric-language-kotlin"

    private val modIdPattern = Regex("[a-z][a-z0-9_-]{1,63}")

    private class Library(val key: String, val label: String, val dependsKeys: List<String>, val placeholder: String?)

    private val libraries = listOf(
        Library(ONECONFIG, "OneConfig", listOf("oneconfig", "oneconfigv1"), "oneconfig_version"),
        Library(FABRIC_LOADER, "Fabric Loader", listOf("fabricloader"), "loader_version"),
        Library(POLYCOMPOSE, "PolyCompose", listOf("polycompose"), null),
    )

    fun check(input: ModJsonInput): List<Problem> {
        val doc = try {
            StrictJson.parse(input.text)
        } catch (_: JsonSyntaxException) {
            return emptyList()
        }
        val root = doc.value as? Map<*, *> ?: return listOf(
            Problem(ValidationRules.modJsonFields, input.file, 1, "fabric.mod.json is not a JSON object."),
        )
        val problems = mutableListOf<Problem>()
        fields(input, doc, root, problems)
        entrypoints(input, doc, root, problems)
        files(input, doc, root, problems)
        bounds(input, doc, root, problems)
        return problems
    }

    private fun fields(input: ModJsonInput, doc: JsonDocument, root: Map<*, *>, problems: MutableList<Problem>) {
        fun report(line: Int?, message: String, fix: String) {
            problems += Problem(ValidationRules.modJsonFields, input.file, line, message, fix)
        }
        val schema = root["schemaVersion"]
        if (schema !is BigDecimal || schema.compareTo(BigDecimal.ONE) != 0) {
            val message = if (schema == null) "fabric.mod.json has no \"schemaVersion\"." else "\"schemaVersion\" is $schema, but Fabric Loader needs 1."
            report(doc.lineOf("schemaVersion") ?: 1, message, "Set \"schemaVersion\": 1.")
        }
        when (val id = root["id"]) {
            null -> report(1, "fabric.mod.json has no \"id\".", "Add \"id\": \"\${mod_id}\".")
            input.modId -> if (!modIdPattern.matches(input.modId)) {
                report(doc.lineOf("id"), "mod id \"${input.modId}\" is not a valid Fabric mod id.", "Change mod.id to lowercase letters, digits, - and _, starting with a letter.")
            }
            else -> report(doc.lineOf("id"), "\"id\" is \"$id\", but mod.id is \"${input.modId}\".", "Set \"id\": \"\${mod_id}\".")
        }
        when (val version = root["version"]) {
            null -> report(1, "fabric.mod.json has no \"version\".", "Add \"version\": \"\${mod_version}\".")
            input.modVersion -> Unit
            else -> report(doc.lineOf("version"), "\"version\" is \"$version\", but mod.version is \"${input.modVersion}\".", "Set \"version\": \"\${mod_version}\".")
        }
        if ((root["name"] as? String).isNullOrBlank()) report(doc.lineOf("name") ?: 1, "fabric.mod.json has no \"name\".", "Add \"name\": \"\${mod_name}\".")
        if (root["environment"] !is String) {
            report(doc.lineOf("environment") ?: 1, "fabric.mod.json has no \"environment\".", "Add \"environment\": \"*\", or \"client\" for a client-only mod.")
        }
        val depends = root["depends"] as? Map<*, *>
        if (input.kotlin && listOf(FABRIC_LANGUAGE_KOTLIN, "oneconfig", "oneconfigv1").none { depends?.containsKey(it) == true }) {
            problems += Problem(ValidationRules.modJsonKotlin, input.file, doc.lineOf("depends") ?: 1, "This mod has Kotlin code, but fabric.mod.json does not depend on $FABRIC_LANGUAGE_KOTLIN or OneConfig.")
        }
        for ((key, placeholder) in listOf("minecraft" to "minecraft_version_range", "fabricloader" to "loader_version")) {
            if (depends?.get(key) == null) {
                val value = if (key == "minecraft") "\${$placeholder}" else ">=\${$placeholder}"
                report(doc.lineOf("depends") ?: 1, "fabric.mod.json has no depends.$key.", "Add \"$key\": \"$value\" to \"depends\".")
            }
        }
    }

    private fun entrypoints(input: ModJsonInput, doc: JsonDocument, root: Map<*, *>, problems: MutableList<Problem>) {
        val entrypoints = root["entrypoints"] as? Map<*, *> ?: return
        for ((type, list) in entrypoints) {
            val entries = list as? List<*> ?: continue
            entries.forEachIndexed { index, entry ->
                val path = listOf("entrypoints", type.toString(), index.toString())
                val (value, line) = when (entry) {
                    is String -> entry to doc.lines[path]
                    is Map<*, *> -> (entry["value"] as? String ?: return@forEachIndexed) to doc.lines[path + "value"]
                    else -> return@forEachIndexed
                }
                val owner = value.substringBefore("::")
                if (!input.classExists(owner)) {
                    problems += Problem(
                        ValidationRules.modJsonEntrypoint,
                        input.file,
                        line,
                        "The \"$type\" entrypoint \"$value\" needs class $owner, which is not compiled for this Minecraft version.",
                    )
                }
            }
        }
    }

    private fun files(input: ModJsonInput, doc: JsonDocument, root: Map<*, *>, problems: MutableList<Problem>) {
        fun require(path: String, line: Int?, what: String) {
            if (!input.resourceExists(path.removePrefix("/"))) {
                problems += Problem(
                    ValidationRules.modJsonFile,
                    input.file,
                    line,
                    "fabric.mod.json names the $what \"$path\", but the processed resources have no such file.",
                    "Add src/main/resources/${path.removePrefix("/")}, or fix the path in fabric.mod.json.",
                )
            }
        }
        (root["mixins"] as? List<*>)?.forEachIndexed { index, entry ->
            when (entry) {
                is String -> require(entry, doc.lineOf("mixins", index.toString()), "mixin config")
                is Map<*, *> -> (entry["config"] as? String)?.let { require(it, doc.lineOf("mixins", index.toString(), "config"), "mixin config") }
            }
        }
        when (val icon = root["icon"]) {
            is String -> require(icon, doc.lineOf("icon"), "icon")
            is Map<*, *> -> icon.forEach { (size, path) -> if (path is String) require(path, doc.lineOf("icon", size.toString()), "icon") }
        }
        (root["accessWidener"] as? String)?.let { require(it, doc.lineOf("accessWidener"), "access widener") }
    }

    private fun bounds(input: ModJsonInput, doc: JsonDocument, root: Map<*, *>, problems: MutableList<Problem>) {
        val depends = root["depends"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val refused = input.advertised.filterNot { FabricVersions.matches(depends["minecraft"], it) }
        if (refused.isNotEmpty()) {
            problems += Problem(
                ValidationRules.modJsonAdvertisedVersion,
                input.file,
                doc.lineOf("depends", "minecraft") ?: 1,
                "This jar would be uploaded for Minecraft ${refused.joinToString()}, but depends.minecraft is \"${depends["minecraft"]}\", so Fabric Loader refuses it there.",
            )
        }
        for (library in libraries) {
            val compiled = input.compiled[library.key] ?: continue
            val keys = library.dependsKeys.filter { depends.containsKey(it) }
            val suggested = library.placeholder?.let { ">=\${$it}" } ?: ">=$compiled"
            if (keys.isEmpty()) {
                if (library.key == ONECONFIG) {
                    problems += Problem(
                        ValidationRules.modJsonDependencyBound,
                        input.file,
                        doc.lineOf("depends") ?: 1,
                        "This mod compiles against OneConfig $compiled, but fabric.mod.json does not depend on it.",
                        "Add \"oneconfigv1\": \"$suggested\" to \"depends\".",
                    )
                }
                continue
            }
            for (key in keys) {
                val predicate = depends[key]
                val bound = FabricVersions.lowerBound(predicate)
                val line = doc.lineOf("depends", key)
                val fix = "Set \"$key\": \"$suggested\" in \"depends\"."
                if (bound == null) {
                    problems += Problem(
                        ValidationRules.modJsonDependencyBound,
                        input.file,
                        line,
                        "depends.$key has no lower bound, but this mod compiles against ${library.label} $compiled and can crash on older versions.",
                        fix,
                    )
                } else if (FabricVersions.compare(bound, compiled) < 0) {
                    problems += Problem(
                        ValidationRules.modJsonDependencyBound,
                        input.file,
                        line,
                        "depends.$key allows $bound, but this mod compiles against ${library.label} $compiled and can crash on older versions.",
                        fix,
                    )
                }
            }
        }
    }
}
