package org.polyfrost.gradle.features.test

import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity

object TestRules {
    private const val TOOL = "polyfrost"

    val mixinTest = Rule(
        "test.mixin-test",
        TOOL,
        Severity.ERROR,
        "Every node runs a generated MixinTest in the test task. It bootstraps Minecraft, turns off REFMAP_REMAP and calls " +
            "MixinEnvironment.audit(), so a mixin that targets a missing method or class fails the build instead of the game.",
        "Fix the mixin named in the failure. Delete the mod's own MixinTest and log4j2.xml copies; the plugin generates both. " +
            "Set polyfrost { tests { mixinTest = false } } only on a node that cannot bootstrap Minecraft in a unit test.",
    )

    val prodSmokeTest = Rule(
        "test.prod-smoke",
        TOOL,
        Severity.ERROR,
        "prodSmokeTest launches the production jar with a small smoke mod that audits every mixin once Minecraft has started, " +
            "then exits with 0 or 1. Fabric and Ornithe use Loom's production client run; Forge 1.20.1 installs the real Forge client " +
            "and launches the reobfuscated jar in it. It uses xvfb on Linux CI and opens a window locally.",
        "Run ./gradlew :<node>:prodSmokeTest. On Fabric, add runtime-only mods it needs with productionRuntimeMods(...) in dependencies. " +
            "On CI install xvfb first; locally close any running game client or pass -P${RunningClients.FORCE_PROPERTY}=true.",
    )

    val unsupportedLoader = Rule(
        "test.unsupported-loader",
        TOOL,
        Severity.ERROR,
        "The generated MixinTest only supports Fabric ${TestPlatform.FIRST_MOJANG_MAPPED}+ and Ornithe ${TestPlatform.ORNITHE_VERSION}, " +
            "and prodSmokeTest adds Forge 1.20.1. NeoForge and Forge nodes skip the generated MixinTest, and NeoForge has no production smoke run.",
        "Do not run prodSmokeTest on NeoForge nodes; check their mixins with runClient and -Dmixin.debug.export=true.",
    )

    val all: List<Rule> = listOf(mixinTest, prodSmokeTest, unsupportedLoader)
}
