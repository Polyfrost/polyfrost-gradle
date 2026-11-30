package org.polyfrost.gradle.features.api

import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity

object ApiRules {
    const val ENTRYPOINT = "api.integration-entrypoint"
    const val ABI_CHANGED = "api.abi-changed"
    const val ABI_NEEDS_KOTLIN = "api.abi-needs-kotlin"
    const val INTEGRATION_VERSION = "api.integration-version"
    const val INTEGRATION_DEPENDS = "api.integration-depends"
    const val LATE_API = "api.late-api-call"
    const val DIRECT_FLAG = "api.direct-flag"

    private const val TOOL = "polyfrost"

    val all: List<Rule> = listOf(
        Rule(
            ENTRYPOINT,
            TOOL,
            Severity.ERROR,
            "A mod with polyfrost { api() } calls the mods that integrate with it through the Fabric entrypoint \"<modid>:integration\", " +
                "where <modid> is the provider. Only the provider loads that class, so it runs only when both mods are installed.",
            "In the integrating mod's fabric.mod.json add \"entrypoints\": { \"<modid>:integration\": [\"your.pkg.YourIntegration\"] }, " +
                "and keep every reference to the provider's API inside that class. The provider reads it with " +
                "FabricLoader.getInstance().getEntrypointContainers(\"<modid>:integration\", <ApiType>.class).",
        ),
        Rule(
            ABI_CHANGED,
            "kotlin-abi",
            Severity.ERROR,
            "The public API in src/api no longer matches abi/<node>.api, so mods built against the old API can crash.",
            "If the change is intended, run ./gradlew :<node>:updateKotlinAbi and commit abi/<node>.api. " +
                "Otherwise restore the old signatures, or add new overloads instead of changing existing ones.",
        ),
        Rule(
            ABI_NEEDS_KOTLIN,
            TOOL,
            Severity.WARNING,
            "API binary compatibility is checked by the Kotlin Gradle plugin, so a mod without kotlin(\"jvm\") gets no ABI check.",
            "Add kotlin(\"jvm\") to the plugins {} block of build.gradle.kts.",
        ),
        Rule(
            INTEGRATION_VERSION,
            TOOL,
            Severity.ERROR,
            "integration(\"<modid>\") needs the provider's version from stonecutter.properties.toml.",
            "Add integration.<modid> = \"<version>\" at the top of stonecutter.properties.toml, or under [\"<minecraft version>\"].",
        ),
        Rule(
            INTEGRATION_DEPENDS,
            TOOL,
            Severity.ERROR,
            "A required integration must be under \"depends\" in fabric.mod.json, and an optional one must not be.",
            "List required integrations under \"depends\". Put optional ones under \"suggests\", or nowhere.",
        ),
        Rule(
            LATE_API,
            TOOL,
            Severity.ERROR,
            "api() has to run while build.gradle.kts is evaluated, because Loom sets up its remap configurations right after.",
            "Call api() directly inside polyfrost { } in build.gradle.kts, not in afterEvaluate or a task.",
        ),
        Rule(
            DIRECT_FLAG,
            TOOL,
            Severity.ERROR,
            "Setting polyfrost.apiEnabled directly skips the API source set setup.",
            "Call api() inside polyfrost { } instead of setting apiEnabled.",
        ),
    )
}
