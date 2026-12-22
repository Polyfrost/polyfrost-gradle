package org.polyfrost.gradle

import dev.kikugie.stonecutter.build.StonecutterBuildExtension
import org.gradle.api.GradleException
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.polyfrost.gradle.features.beta.BetaBuild

class ModContext(
    val project: Project,
    val sc: StonecutterBuildExtension,
    val catalog: Catalog = Catalog.default,
    val modToml: Catalog? = Catalog.read(project.rootDir.resolve(MOD_TOML)),
) {
    val mcVersion: String = sc.current.version
    val nodeName: String = sc.current.project
    val loader: ModLoader = ModLoader.requireNode(nodeName)
    val isOrnithe: Boolean = loader == ModLoader.ORNITHE
    val isForgeLike: Boolean = loader.isForgeLike
    val isUnobfuscated: Boolean = sc.current.parsed > "26"
    val isActive: Boolean = sc.active?.project == nodeName
    val requiredJava: JavaVersion = JavaLevels.forMinecraft(::compareMc)

    val lookup: PropertyLookup = PropertyLookup(
        PropertyLookup.scopesFor(nodeName, mcVersion, loader),
        catalog,
        modToml,
        { key -> sc.properties.getOrNull(key) },
        { key -> sc.properties.rawOrNull(*key.split('.').toTypedArray())?.let(Catalog::listValue) },
    )

    val modId: String by lazy { requireLocal("mod.id") }
    val modName: String by lazy { requireLocal("mod.name") }
    val modVersion: String by lazy { requireLocal("mod.version") }
    val isBeta: Boolean = BetaBuild.enabled(project)
    val buildVersion: String by lazy { BetaBuild.version(modVersion, isBeta) }
    val defaultGroup: String by lazy { PolyProperties.requireDefaultGroup(project) }
    val modGroup: String by lazy { lookup.local("mod.group") ?: defaultGroup }
    val modDescription: String by lazy { lookup.local("mod.description").orEmpty() }

    fun compareMc(other: String): Int = sc.current.parsed.compareTo(other)

    fun atLeast(version: String): Boolean = compareMc(version) >= 0

    fun eval(predicate: String): Boolean = sc.eval(mcVersion, predicate)

    fun prop(vararg keys: String): String? = lookup.find(*keys)

    fun localProp(vararg keys: String): String? = lookup.local(*keys)

    fun propList(key: String): List<String> = lookup.findList(key).orEmpty()

    fun requireProp(vararg keys: String): String = prop(*keys) ?: throw GradleException(
        "No value for ${keys.first()} on $nodeName (Minecraft $mcVersion): it is in neither $MOD_TOML " +
            "nor the polyfrost-gradle catalog. Add ${keys.first()} = \"...\" under [\"$mcVersion\"] in $MOD_TOML, " +
            "or under [\"$nodeName\"] for this node only.",
    )

    private fun requireLocal(key: String): String = lookup.local(key) ?: throw GradleException(
        "$MOD_TOML has no $key. Add $key = \"...\" at the top of the file.",
    )

    companion object {
        const val MOD_TOML = "stonecutter.properties.toml"
        const val DEFAULT_GROUP = "org.polyfrost"
    }
}
