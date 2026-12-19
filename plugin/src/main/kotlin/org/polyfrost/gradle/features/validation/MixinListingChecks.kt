package org.polyfrost.gradle.features.validation

class LoadedMixinConfig(val file: String, val doc: JsonDocument)

object MixinListingChecks {
    private val sides = listOf("mixins", "client", "server")

    /**
     * Picks the mixin configs that code registers at runtime, such as with Mixins.addConfiguration, by finding
     * their resource paths among the compiled string constants.
     */
    fun registeredConfigs(resources: Iterable<String>, index: ClassIndex): List<String> {
        val constants = index.strings.mapTo(hashSetOf()) { it.value }
        return resources.filter { it.endsWith(".json") && it in constants }
    }

    fun check(configs: List<LoadedMixinConfig>, index: ClassIndex): List<Problem> {
        val problems = mutableListOf<Problem>()
        val listed = hashSetOf<String>()
        val pluginPackages = mutableListOf<String>()
        for (config in configs) {
            val root = config.doc.value as? Map<*, *> ?: continue
            val pkg = (root["package"] as? String).orEmpty()
            if (!(root["plugin"] as? String).isNullOrBlank()) pluginPackages += pkg.replace('.', '/') + "/"
            for (side in sides) {
                val entries = root[side] as? List<*> ?: continue
                entries.forEachIndexed { i, entry ->
                    val name = entry as? String ?: return@forEachIndexed
                    val binary = if (pkg.isEmpty()) name else "$pkg.$name"
                    listed += binary.replace('.', '/')
                    if (!index.hasClass(binary)) {
                        problems += Problem(
                            ValidationRules.mixinMissingClass,
                            config.file,
                            config.doc.lineOf(side, i.toString()),
                            "Mixin config ${config.file.substringAfterLast('/')} lists \"$name\" under \"$side\", but $binary is not compiled for this Minecraft version.",
                        )
                    }
                }
            }
        }
        val constants = index.strings.mapTo(hashSetOf()) { it.value }
        fun supplied(name: String) = pluginPackages.any { pkg -> name.startsWith(pkg) && name.removePrefix(pkg).replace('/', '.') in constants }
        for ((name, source) in index.mixins) {
            if (name in listed || supplied(name)) continue
            problems += Problem(
                ValidationRules.mixinUnlisted,
                source,
                null,
                "${name.replace('/', '.')} is annotated with @Mixin, but no mixin config loaded by fabric.mod.json lists it, so it never applies.",
            )
        }
        return problems
    }
}
