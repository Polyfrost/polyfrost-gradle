package org.polyfrost.gradle.features.test

import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity

object TestRules {
    private const val TOOL = "polyfrost"

    val mixinTest = Rule(
        "test.mixin-test",
        TOOL,
        Severity.ERROR,
        "The generated MixinTest applies every mixin.",
        "Fix the mixin named in the failure. Delete the mod's own MixinTest and log4j2.xml copies; the plugin generates both. " +
            "Set polyfrost { tests { mixinTest = false } } only on a node that cannot bootstrap Minecraft in a unit test.",
    )

    val prodSmokeTest = Rule(
        "test.prod-smoke",
        TOOL,
        Severity.ERROR,
        "prodSmokeTest starts the game with the production jar and applies every mixin.",
        "Run ./gradlew :<node>:prodSmokeTest. On Fabric, add runtime-only mods it needs with productionRuntimeMods(...) in dependencies. " +
            "On CI install xvfb first; locally close any running game client or pass -P${RunningClients.FORCE_PROPERTY}=true.",
    )

    val unsupportedLoader = Rule(
        "test.unsupported-loader",
        TOOL,
        Severity.ERROR,
        "MixinTest or prodSmokeTest does not support this loader or Minecraft version.",
        "Do not run prodSmokeTest on NeoForge nodes; check their mixins with runClient and -Dmixin.debug.export=true.",
    )

    val all: List<Rule> = listOf(mixinTest, prodSmokeTest, unsupportedLoader)
}
