package org.polyfrost.gradle.features.validation

import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity

data class Problem(
    val rule: Rule,
    val file: String,
    val line: Int?,
    val message: String,
    val fix: String = rule.fix,
) {
    val severity: Severity get() = rule.severity

    fun format(): String {
        val location = if (line != null) "$file:$line" else file
        return "$location: [${rule.tool}:${rule.id}] $message -> $fix"
    }
}

object ValidationRules {
    private const val TOOL = "polyfrost"

    val mixinConfigRequired = Rule(
        "validation.mixin-config-required",
        TOOL,
        Severity.ERROR,
        "Mixin configs must set \"required\": true.",
        "Set \"required\": true in the mixin config.",
    )

    val mixinDefaultRequire = Rule(
        "validation.mixin-default-require",
        TOOL,
        Severity.ERROR,
        "Mixin configs must set \"injectors\": { \"defaultRequire\": 1 }.",
        "Add \"injectors\": { \"defaultRequire\": 1 } to the mixin config.",
    )

    val mixinCompatibilityLevel = Rule(
        "validation.mixin-compatibility-level",
        TOOL,
        Severity.ERROR,
        "compatibilityLevel must match this Minecraft version's Java version.",
        "Set \"compatibilityLevel\": \"\${java}\"; polyfrost-gradle expands it to JAVA_<n> for each Minecraft version.",
    )

    val mixinMinVersion = Rule(
        "validation.mixin-min-version",
        TOOL,
        Severity.ERROR,
        "A mixin config must set \"minVersion\": \"0.8\".",
        "Set \"minVersion\": \"0.8\" in the mixin config.",
    )

    val mixinUnlisted = Rule(
        "validation.mixin-unlisted",
        TOOL,
        Severity.ERROR,
        "A @Mixin class is not listed in any loaded mixin config, so it never applies.",
        "Move the class into the package of a mixin config that fabric.mod.json loads, or name that config with @MixinEnvironment, so Fletching Table registers it.",
    )

    val mixinListed = Rule(
        "validation.mixin-listed",
        TOOL,
        Severity.ERROR,
        "Mixin configs in src/main/resources must not list classes.",
        "Empty the \"mixins\", \"client\" and \"server\" arrays, delete stub classes and versioned entries that only served the list, and use @MixinEnvironment or @MixinIgnore where the package alone does not pick the right config.",
    )

    val mixinInitialiser = Rule(
        "validation.mixin-initialiser",
        TOOL,
        Severity.ERROR,
        "Mixin does not copy a field initialiser of a mixin into the target class.",
        "Assign the field in an @Inject at the TAIL of <init>, or declare last an initialised field whose initialiser calls no method on a later line than its first.",
    )

    val mixinTarget = Rule(
        "validation.mixin-target",
        TOOL,
        Severity.ERROR,
        "An injector matches nothing in the classes this Minecraft version compiles against.",
        "Fix the target, or set expect = 0 on the injector if it may match nothing here.",
    )

    val mixinAmbiguousTarget = Rule(
        "validation.mixin-ambiguous-target",
        TOOL,
        Severity.ERROR,
        "An injector names an overloaded method without its descriptor, so Mixin takes whichever comes first in the class file.",
        "Add the descriptor to \"method\", or * after the name to inject into all of them.",
    )

    val mixinMissingClass = Rule(
        "validation.mixin-missing-class",
        TOOL,
        Severity.ERROR,
        "A mixin config lists a class that is not compiled for this Minecraft version.",
        "Remove the entry, fix its name, or move it to a config that is only loaded on the versions where the class exists.",
    )

    val accessWidener = Rule(
        "validation.access-widener",
        "loom",
        Severity.ERROR,
        "An access widener or class tweaker entry does not match this version's Minecraft jar.",
        "Fix or remove the entry that Loom reports, or wrap it in a Stonecutter condition for the versions where the target exists.",
    )

    val modJsonFields = Rule(
        "validation.mod-json-fields",
        TOOL,
        Severity.ERROR,
        "fabric.mod.json must set schemaVersion 1, id, version, name, environment, and depends on minecraft and fabricloader.",
        "Add the missing field to src/main/resources/fabric.mod.json.",
    )

    val modJsonKotlin = Rule(
        "validation.mod-json-kotlin",
        TOOL,
        Severity.ERROR,
        "fabric.mod.json depends on neither Fabric Language Kotlin nor OneConfig.",
        "Add \"fabric-language-kotlin\": \"*\" to \"depends\", or depend on OneConfig.",
    )

    val modJsonEntrypoint = Rule(
        "validation.mod-json-entrypoint",
        TOOL,
        Severity.ERROR,
        "An entrypoint names a class that is not compiled for this Minecraft version.",
        "Fix the class name in \"entrypoints\", or make sure the class compiles on this version.",
    )

    val modJsonFile = Rule(
        "validation.mod-json-file",
        TOOL,
        Severity.ERROR,
        "fabric.mod.json points at a mixin config, icon or access widener that is not in the processed resources.",
        "Add the file under src/main/resources, or fix the path in fabric.mod.json.",
    )

    val modJsonDependencyBound = Rule(
        "validation.mod-json-dependency-bound",
        TOOL,
        Severity.ERROR,
        "A depends entry for oneconfig, fabricloader or polycompose allows versions older than the one this mod compiles against.",
        "Raise the lower bound to the compiled version, e.g. \">=\${oneconfig_version}\" or \">=\${loader_version}\".",
    )

    val modJsonAdvertisedVersion = Rule(
        "validation.mod-json-advertised-version",
        TOOL,
        Severity.ERROR,
        "mod.mc_releases lists a Minecraft version that fabric.mod.json refuses.",
        "Drop the version from mod.mc_releases, or widen mod.mc_compat if the jar really runs there.",
    )

    val modJsonLoader = Rule(
        "validation.mod-json-loader",
        TOOL,
        Severity.ERROR,
        "polyfrost { modJson { onlyOn(...) } } only knows the loaders fabric, ornithe, neoforge and forge.",
        "Use onlyOn(\"fabric\"), onlyOn(\"ornithe\"), onlyOn(\"neoforge\") or onlyOn(\"forge\").",
    )

    val shaderVersion = Rule(
        "validation.shader-version",
        TOOL,
        Severity.ERROR,
        "The first line of a shader must be its #version line. Before 26.3, Minecraft puts #define lines right after the first line.",
        "Move the #version line to the top, above comments and Stonecutter conditions. If it differs between Minecraft versions, use a separate file per version.",
    )

    val shaderLocation = Rule(
        "validation.shader-location",
        TOOL,
        Severity.ERROR,
        "Since 26.3, every shader input and output needs a location. Without one, the shader does not compile.",
        "Write layout(location = 0) in front of it, with a number of its own. Inputs and vertex outputs also need #extension GL_ARB_separate_shader_objects : require.",
    )

    val langMissingKey = Rule(
        "validation.lang-missing-key",
        TOOL,
        Severity.ERROR,
        "A translation key used in code is missing from en_us.json.",
        "Add the key with its English text to assets/<modid>/lang/en_us.json.",
    )

    val langUnusedKey = Rule(
        "validation.lang-unused-key",
        TOOL,
        Severity.WARNING,
        "en_us.json defines a key that no compiled class or resource uses.",
        "Remove the key from every lang file, or use it.",
    )

    val langDuplicateKey = Rule(
        "validation.lang-duplicate-key",
        TOOL,
        Severity.ERROR,
        "A lang file defines the same key twice.",
        "Delete one of the two entries and keep the text you want.",
    )

    val langUnknownKey = Rule(
        "validation.lang-unknown-locale-key",
        TOOL,
        Severity.WARNING,
        "A locale defines a key that en_us.json does not have.",
        "Add the key to en_us.json, or remove it from this locale.",
    )

    val jsonSyntax = Rule(
        "validation.json-syntax",
        TOOL,
        Severity.ERROR,
        "A .json or .mcmeta file is not strict JSON.",
        "Fix the syntax at the reported line: no trailing commas, double-quoted keys and strings, and comments only in mixin configs.",
    )

    val modEntry = Rule(
        "validation.mod-entry",
        TOOL,
        Severity.ERROR,
        "A NeoForge or Forge node has no class annotated @Mod(\"<mod id>\").",
        "Add a class annotated @Mod(\"<mod id>\") for that loader, in a Stonecutter block such as //? if forgelike { ... //?}.",
    )

    val all: List<Rule> = listOf(
        mixinConfigRequired,
        mixinDefaultRequire,
        mixinCompatibilityLevel,
        mixinMinVersion,
        mixinUnlisted,
        mixinListed,
        mixinMissingClass,
        mixinInitialiser,
        mixinTarget,
        mixinAmbiguousTarget,
        accessWidener,
        modJsonFields,
        modJsonKotlin,
        modJsonEntrypoint,
        modJsonFile,
        modJsonDependencyBound,
        modJsonAdvertisedVersion,
        modJsonLoader,
        shaderVersion,
        shaderLocation,
        langMissingKey,
        langUnusedKey,
        langDuplicateKey,
        langUnknownKey,
        jsonSyntax,
        modEntry,
    )
}
