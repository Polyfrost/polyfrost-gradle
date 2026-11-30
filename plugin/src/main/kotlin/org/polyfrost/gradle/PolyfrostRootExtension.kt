package org.polyfrost.gradle

import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty

abstract class PolyfrostRootExtension @Inject constructor(objects: ObjectFactory) {
    val replacements: ReplacementsSpec = objects.newInstance(ReplacementsSpec::class.java)
    val release: ReleaseSpec = objects.newInstance(ReleaseSpec::class.java)
    val format: FormatSpec = objects.newInstance(FormatSpec::class.java)

    fun replacements(action: Action<ReplacementsSpec>) = action.execute(replacements)

    fun release(action: Action<ReleaseSpec>) = action.execute(release)

    fun format(action: Action<FormatSpec>) = action.execute(format)
}

abstract class ReplacementsSpec @Inject constructor(objects: ObjectFactory) {
    val sets: SetProperty<String> = objects.setProperty(String::class.java)

    val forgePackages: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)

    fun legacyNames() {
        sets.add(LEGACY_NAMES)
    }

    fun classTweakerNamed() {
        sets.add(CLASS_TWEAKER_NAMED)
    }

    fun forgePackages(enabled: Boolean = true) {
        forgePackages.set(enabled)
    }

    companion object {
        const val LEGACY_NAMES = "legacyNames"
        const val CLASS_TWEAKER_NAMED = "classTweakerNamed"
    }
}

abstract class ReleaseSpec @Inject constructor(objects: ObjectFactory) {
    val push: Property<Boolean> = objects.property(Boolean::class.javaObjectType).convention(true)
}

abstract class FormatSpec @Inject constructor(objects: ObjectFactory) {
    val ratchetFrom: Property<String> = objects.property(String::class.java)
}
