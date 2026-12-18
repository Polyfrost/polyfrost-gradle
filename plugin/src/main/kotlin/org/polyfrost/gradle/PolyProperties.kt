package org.polyfrost.gradle

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.Provider
import org.polyfrost.gradle.features.publish.PolyfrostMaven
import org.polyfrost.gradle.features.publish.PublishTargets

/**
 * Reads the plugin's `polyfrost.*` Gradle properties under the namespace a build picks with `polyfrost.namespace`.
 *
 * With `polyfrost.namespace=acme`, `polyfrost.publish.dryRun` is read only from `acme.publish.dryRun`. The
 * `polyfrost.*` key is never used as a fallback: when it is set it is ignored with a warning, so a flag meant for this
 * build is not lost without notice. Keys in [PER_NAMESPACE] are ignored without a warning, because they live in the
 * user `gradle.properties` that every build on the machine shares.
 */
class PolyProperties(
    val namespace: String?,
    private val raw: (String) -> String?,
    private val rawEnv: (String) -> String? = { null },
    private val warn: (String) -> Unit = {},
) {
    /** The key this build reads [name] from, and the one to name in messages. */
    fun key(name: String): String =
        if (namespace == null || !name.startsWith(PREFIX)) name else namespace + "." + name.removePrefix(PREFIX)

    operator fun get(name: String): String? {
        val key = key(name)
        if (key != name && name !in PER_NAMESPACE && raw(name) != null) {
            warn("The Gradle property $name is ignored, because this build reads its properties as $namespace.* ($NAMESPACE=$namespace). Set $key instead.")
        }
        return raw(key)
    }

    /** The environment variable this build reads in place of `POLYFROST_<suffix>`, like `ACME_BETA`. */
    fun envName(suffix: String): String = (namespace ?: DEFAULT).uppercase().replace(NON_ENV, "_") + "_" + suffix

    /** Reads [envName]. `POLYFROST_<suffix>` is ignored in a namespaced build, with a warning unless it is empty or `false`. */
    fun env(suffix: String): String? {
        val name = envName(suffix)
        val default = DEFAULT.uppercase() + "_" + suffix
        val ignored = rawEnv(default)?.trim()
        if (name != default && !ignored.isNullOrEmpty() && !ignored.equals("false", ignoreCase = true)) {
            warn("The environment variable $default is ignored, because this build reads its properties as $namespace.* ($NAMESPACE=$namespace). Set $name instead.")
        }
        return rawEnv(name)
    }

    companion object {
        const val NAMESPACE = "polyfrost.namespace"
        const val GROUP = "polyfrost.group"
        private const val PREFIX = "polyfrost."
        private const val DEFAULT = "polyfrost"
        private const val WARNED = "polyfrost.namespace.warned"
        private val VALID = Regex("[A-Za-z][A-Za-z0-9_-]*(\\.[A-Za-z][A-Za-z0-9_-]*)*")
        private val NON_ENV = Regex("[^A-Z0-9]")

        val PER_NAMESPACE: Set<String> = setOf(
            PublishTargets.MODRINTH_TOKEN,
            PublishTargets.CURSEFORGE_TOKEN,
            PublishTargets.GITHUB_TOKEN,
            PolyfrostMaven.URL_PROPERTY,
            PolyfrostMaven.BASE_PROPERTY,
            PolyfrostMaven.USERNAME,
            PolyfrostMaven.TOKEN,
        )

        fun namespace(value: String?): String? {
            val trimmed = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
            if (!VALID.matches(trimmed)) {
                throw GradleException(
                    "$NAMESPACE is \"$trimmed\", which can't start a Gradle property name. Use letters, digits, '-' and '_', like $NAMESPACE=mynamespace.",
                )
            }
            return trimmed.takeUnless { it == DEFAULT }
        }

        fun of(project: Project): PolyProperties = PolyProperties(
            namespace(project.providers.gradleProperty(NAMESPACE).orNull),
            { project.providers.gradleProperty(it).orNull },
            { project.providers.environmentVariable(it).orNull },
        ) { message -> if (warnedOnce(project, message)) project.logger.warn("warning: $message") }

        fun get(project: Project, name: String): String? = of(project)[name]

        fun key(project: Project, name: String): String = of(project).key(name)

        fun provider(project: Project, name: String): Provider<String> {
            val properties = of(project)
            // Reading the key once warns now about an ignored polyfrost.* key.
            properties[name]
            return project.providers.gradleProperty(properties.key(name))
        }

        /** The Maven group for this build when a mod sets none: `<namespace>.group`, or org.polyfrost without a namespace. */
        fun defaultGroup(project: Project): String {
            val properties = of(project)
            properties[GROUP]?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
            if (properties.namespace == null) return ModContext.DEFAULT_GROUP
            throw GradleException(
                "This build has no Maven group: mod.group is not set and neither is ${properties.key(GROUP)}. " +
                    "Set mod.group in ${ModContext.MOD_TOML}, or ${properties.key(GROUP)} in gradle.properties.",
            )
        }

        @Synchronized
        private fun warnedOnce(project: Project, message: String): Boolean {
            val extra = (project.gradle as ExtensionAware).extensions.extraProperties
            @Suppress("UNCHECKED_CAST")
            val warned = (if (extra.has(WARNED)) extra.get(WARNED) else mutableSetOf<String>().also { extra.set(WARNED, it) }) as MutableSet<String>
            return warned.add(message)
        }
    }
}
