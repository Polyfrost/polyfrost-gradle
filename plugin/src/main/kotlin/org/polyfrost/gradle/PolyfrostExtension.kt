package org.polyfrost.gradle

import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.Named
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.SetProperty
import org.polyfrost.gradle.features.PublishFeature
import org.polyfrost.gradle.features.publish.ReleaseNames
import org.polyfrost.gradle.features.validation.ModJsonEntrypoint

abstract class PolyfrostExtension @Inject constructor(internal val context: ModContext, objects: ObjectFactory) {
    val oneconfigEnabled: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(false)
    val oneconfigModules: ListProperty<String> = objects.listProperty(String::class.java)
    val fabricApi: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)
    val mixinConstraintsEnabled: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(false)
    val apiEnabled: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(false)
    val integrations: MapProperty<String, Boolean> = objects.mapProperty(String::class.java, Boolean::class.javaObjectType)
    val integrationGroups: MapProperty<String, String> = objects.mapProperty(String::class.java, String::class.java)
    val integrationSlugs: MapProperty<String, String> = objects.mapProperty(String::class.java, String::class.java)
    val javaSource: Property<Int> = objects.property(Int::class.javaObjectType)
    val jarName: Property<String> = objects.property(String::class.java).convention(ReleaseNames.DEFAULT_JAR_NAME)
    val jarVersion: Property<String> = objects.property(String::class.java)
    val jarLicense: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)
    val classTweaker: Property<String> = objects.property(String::class.java)
    val buildInfo: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)

    val modJson: ModJsonSpec = objects.newInstance(ModJsonSpec::class.java)
    val publishing: PublishingSpec = objects.newInstance(PublishingSpec::class.java)
    val lint: LintSpec = objects.newInstance(LintSpec::class.java)
    val tests: TestsSpec = objects.newInstance(TestsSpec::class.java)

    fun oneconfig(vararg modules: String) {
        oneconfigEnabled.set(true)
        oneconfigModules.addAll(*modules)
    }

    /**
     * Bundles Moulberry's MixinConstraints, so `@IfModLoaded`, `@IfModAbsent`, `@IfMinecraftVersion` and
     * `@IfDevEnvironment` gate mixins. A mixin plugin of the mod's own has to extend `PolyfrostConstraintsPlugin`.
     */
    fun mixinConstraints() {
        mixinConstraintsEnabled.set(true)
    }

    private val apiActions = mutableListOf<Action<PolyfrostExtension>>()

    fun api() {
        if (apiEnabled.get()) return
        apiEnabled.set(true)
        apiActions.forEach { it.execute(this) }
    }

    fun whenApiEnabled(action: Action<PolyfrostExtension>) {
        if (apiEnabled.get()) action.execute(this) else apiActions += action
    }

    /**
     * Builds against [modid]'s API and runs with the full mod in dev. The API is looked up under [group], which defaults
     * to this build's default group (see `polyfrost.group`). The full mod comes from Modrinth, where [modrinth] is its
     * slug or project ID, or from Maven next to the API if that is `null`.
     */
    fun integration(modid: String, optional: Boolean = false, group: String? = null, modrinth: String? = modid) {
        integrations.put(modid, optional)
        integrationSlugs.put(modid, modrinth.orEmpty())
        if (group != null) integrationGroups.put(modid, group)
    }

    fun modJson(action: Action<ModJsonSpec>) = action.execute(modJson)

    fun publishing(action: Action<PublishingSpec>) = action.execute(publishing)

    fun lint(action: Action<LintSpec>) = action.execute(lint)

    fun tests(action: Action<TestsSpec>) = action.execute(tests)

    fun prop(key: String): String = context.requireProp(key)

    fun propOrNull(key: String): String? = context.prop(key)

    fun defaultClassTweaker(): String = "${context.modId}.ct"

    fun classTweakerName(): Provider<String> = classTweaker.orElse(defaultClassTweaker())

}

abstract class ModJsonSpec @Inject constructor(objects: ObjectFactory) {
    val loaders: NamedDomainObjectContainer<LoaderEntriesSpec> =
        objects.domainObjectContainer(LoaderEntriesSpec::class.java)
    val properties: MapProperty<String, String> = objects.mapProperty(String::class.java, String::class.java)
    val optionalMixinConfigs: SetProperty<String> = objects.setProperty(String::class.java)

    fun onlyOn(loader: String, action: Action<LoaderEntriesSpec>) = action.execute(loaders.maybeCreate(loader))

    fun property(name: String, value: String) {
        properties.put(name, value)
    }

    fun optionalMixins(vararg configs: String) {
        optionalMixinConfigs.addAll(*configs)
    }
}

abstract class LoaderEntriesSpec @Inject constructor(private val name: String, objects: ObjectFactory) : Named {
    val mixins: ListProperty<String> = objects.listProperty(String::class.java)
    val depends: MapProperty<String, String> = objects.mapProperty(String::class.java, String::class.java)
    val accessWidenerEnabled: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(false)
    val entrypoints: ListProperty<ModJsonEntrypoint> = objects.listProperty(ModJsonEntrypoint::class.java)
    val fields: ListProperty<String> = objects.listProperty(String::class.java)

    override fun getName(): String = name

    fun mixin(vararg configs: String) {
        mixins.addAll(*configs)
    }

    fun depends(modid: String, version: String = "*") {
        depends.put(modid, version)
    }

    fun accessWidener() {
        accessWidenerEnabled.set(true)
    }

    fun entrypoint(name: String, value: String, adapter: String? = null) {
        entrypoints.add(ModJsonEntrypoint(name, value, adapter))
    }

    fun field(vararg paths: String) {
        fields.addAll(*paths)
    }
}

abstract class PublishingSpec @Inject constructor(objects: ObjectFactory) {
    val modrinth: PlatformSpec = objects.newInstance(PlatformSpec::class.java)
    val curseforge: PlatformSpec = objects.newInstance(PlatformSpec::class.java)
    val maven: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(false)
    val displayName: Property<String> = objects.property(String::class.java).convention(ReleaseNames.DEFAULT_NAME)
    val versionNumber: Property<String> = objects.property(String::class.java).convention(ReleaseNames.DEFAULT_VERSION)
    val mavenArtifactId: Property<String> = objects.property(String::class.java).convention(ReleaseNames.DEFAULT_ARTIFACT_ID)
    val mavenVersion: Property<String> = objects.property(String::class.java).convention(ReleaseNames.DEFAULT_MAVEN_VERSION)
    val mavenDependencies: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(false)
    val mavenPublication: Property<String> = objects.property(String::class.java).convention(PublishFeature.MAVEN_PUBLICATION)
    val mavenRepositories: ListProperty<String> = objects.listProperty(String::class.java)
    val releaseType: Property<String> = objects.property(String::class.java)
    val rawChangelog: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(false)

    fun mavenRepositories(vararg names: String) {
        mavenRepositories.addAll(*names)
    }

    fun modrinth(action: Action<PlatformSpec>) = action.execute(modrinth)

    fun curseforge(action: Action<PlatformSpec>) = action.execute(curseforge)
}

abstract class PlatformSpec @Inject constructor(objects: ObjectFactory) {
    val requiredSlugs: ListProperty<String> = objects.listProperty(String::class.java)
    val optionalSlugs: ListProperty<String> = objects.listProperty(String::class.java)

    fun requires(vararg slugs: String) {
        requiredSlugs.addAll(*slugs)
    }

    fun optional(vararg slugs: String) {
        optionalSlugs.addAll(*slugs)
    }
}

abstract class LintSpec @Inject constructor(objects: ObjectFactory) {
    val errors: SetProperty<String> = objects.setProperty(String::class.java)
    val warnings: SetProperty<String> = objects.setProperty(String::class.java)
    val disabled: SetProperty<String> = objects.setProperty(String::class.java)
    val javaWarningsAsErrors: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)
    val kotlinWarningsAsErrors: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)
    val ignoredLangKeys: SetProperty<String> = objects.setProperty(String::class.java)
    val javaPackages: SetProperty<String> = objects.setProperty(String::class.java)

    // a value instead of a convention, because addAll would drop a convention
    val noMixinPackages: SetProperty<String> = objects.setProperty(String::class.java).value(setOf("org.polyfrost"))
    val allowMixinPackages: SetProperty<String> = objects.setProperty(String::class.java)

    fun error(vararg checks: String) {
        errors.addAll(*checks)
    }

    fun warn(vararg checks: String) {
        warnings.addAll(*checks)
    }

    fun disable(vararg checks: String) {
        disabled.addAll(*checks)
    }

    fun ignoreLangKeys(vararg keys: String) {
        ignoredLangKeys.addAll(*keys)
    }

    /**
     * Allows Java classes in [packages] and their subpackages, such as an API that other mods' Java code links against.
     */
    fun javaPackages(vararg packages: String) {
        javaPackages.addAll(*packages)
    }
}

abstract class TestsSpec @Inject constructor(objects: ObjectFactory) {
    val mixinTest: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)
}
