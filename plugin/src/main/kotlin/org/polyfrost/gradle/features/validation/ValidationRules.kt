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
        "Every mixin config must set \"required\": true, so a mixin that fails to apply stops dev runs and tests. The released jar has it turned off.",
        "Set \"required\": true in the mixin config.",
    )

    val mixinDefaultRequire = Rule(
        "validation.mixin-default-require",
        TOOL,
        Severity.ERROR,
        "Every mixin config must set \"injectors\": { \"defaultRequire\": 1 }, so an injector that matches nothing stops dev runs and tests. The released jar has it turned off.",
        "Add \"injectors\": { \"defaultRequire\": 1 } to the mixin config.",
    )

    val mixinCompatibilityLevel = Rule(
        "validation.mixin-compatibility-level",
        TOOL,
        Severity.ERROR,
        "A mixin config's compatibilityLevel must match the Java version this Minecraft version compiles for.",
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
        "A class annotated with @Mixin is not listed in any mixin config that fabric.mod.json loads, so it never applies.",
        "Move the class into the package of a mixin config that fabric.mod.json loads, or name that config with @MixinEnvironment, so Fletching Table registers it.",
    )

    val mixinListed = Rule(
        "validation.mixin-listed",
        TOOL,
        Severity.ERROR,
        "A mixin config in src/main/resources lists classes, but Fletching Table registers every @Mixin class compiled for each node.",
        "Empty the \"mixins\", \"client\" and \"server\" arrays, delete stub classes and versioned entries that only served the list, and use @MixinEnvironment or @MixinIgnore where the package alone does not pick the right config.",
    )

    val mixinInitialiser = Rule(
        "validation.mixin-initialiser",
        TOOL,
        Severity.ERROR,
        "Mixin does not copy a field initialiser of a mixin into the target class. Mixin finds initialisers by line number, and javac gives the constructor's return the first line of the last initialiser when that initialiser calls a method on a later line.",
        "Assign the field in an @Inject at the TAIL of <init>, or declare last an initialised field whose initialiser calls no method on a later line than its first.",
    )

    val mixinMissingClass = Rule(
        "validation.mixin-missing-class",
        TOOL,
        Severity.ERROR,
        "A mixin config lists a class that is not compiled for this Minecraft version, so Mixin fails to load it.",
        "Remove the entry, fix its name, or move it to a config that is only loaded on the versions where the class exists.",
    )

    val accessWidener = Rule(
        "validation.access-widener",
        "loom",
        Severity.ERROR,
        "Loom's validateAccessWidener checks every class tweaker or access widener entry against this version's Minecraft jar.",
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
        "A Kotlin mod on Fabric or Ornithe needs the Kotlin libraries from Fabric Language Kotlin at runtime, but fabric.mod.json depends on neither it nor OneConfig, which brings it.",
        "Add \"fabric-language-kotlin\": \"*\" to \"depends\", or depend on OneConfig.",
    )

    val modJsonEntrypoint = Rule(
        "validation.mod-json-entrypoint",
        TOOL,
        Severity.ERROR,
        "An entrypoint in fabric.mod.json names a class that is not compiled for this Minecraft version, so Fabric Loader crashes on start.",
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
        "mod.mc_releases lists a Minecraft version that depends.minecraft in fabric.mod.json refuses, so players would download a jar that doesn't start.",
        "Drop the version from mod.mc_releases, or widen mod.mc_compat if the jar really runs there.",
    )

    val modJsonLoader = Rule(
        "validation.mod-json-loader",
        TOOL,
        Severity.ERROR,
        "polyfrost { modJson { onlyOn(...) } } only knows the loaders fabric, ornithe, neoforge and forge.",
        "Use onlyOn(\"fabric\"), onlyOn(\"ornithe\"), onlyOn(\"neoforge\") or onlyOn(\"forge\").",
    )

    val langMissingKey = Rule(
        "validation.lang-missing-key",
        TOOL,
        Severity.ERROR,
        "Code uses a translation key with this mod's prefix that en_us.json does not define, so players see the raw key.",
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
        "A lang file defines the same key twice; Minecraft silently keeps only the last value.",
        "Delete one of the two entries and keep the text you want.",
    )

    val langUnknownKey = Rule(
        "validation.lang-unknown-locale-key",
        TOOL,
        Severity.WARNING,
        "A non-English lang file defines a key that en_us.json does not have, so the translation is dead or the English text is missing.",
        "Add the key to en_us.json, or remove it from this locale.",
    )

    val jsonSyntax = Rule(
        "validation.json-syntax",
        TOOL,
        Severity.ERROR,
        "A .json or .mcmeta resource does not parse as strict JSON, so Minecraft or Fabric Loader fails to load it. Mixin configs may also have // and /* */ comments, which Mixin accepts.",
        "Fix the syntax at the reported line: no trailing commas, double-quoted keys and strings, and comments only in mixin configs.",
    )

    val modEntry = Rule(
        "validation.mod-entry",
        TOOL,
        Severity.ERROR,
        "A NeoForge or Forge node needs a class annotated @Mod(\"<mod id>\"), because that loader has no fabric.mod.json entrypoints.",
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
        accessWidener,
        modJsonFields,
        modJsonKotlin,
        modJsonEntrypoint,
        modJsonFile,
        modJsonDependencyBound,
        modJsonAdvertisedVersion,
        modJsonLoader,
        langMissingKey,
        langUnusedKey,
        langDuplicateKey,
        langUnknownKey,
        jsonSyntax,
        modEntry,
    )
}
