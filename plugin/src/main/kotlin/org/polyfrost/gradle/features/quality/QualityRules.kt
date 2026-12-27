package org.polyfrost.gradle.features.quality

import com.google.gson.JsonParser
import org.polyfrost.gradle.Rule
import org.polyfrost.gradle.Severity

object QualityRules {
    const val ERRORPRONE = "errorprone"
    const val MIXIN_LINT = "mixin-lint"
    const val JAVAC = "javac"
    const val KOTLINC = "kotlinc"
    const val DETEKT = "detekt"
    const val POLYFROST = "polyfrost"

    const val JAVAC_WERROR = "quality.javac-werror"
    const val KOTLINC_WERROR = "quality.kotlinc-werror"
    const val DETEKT_GENERAL = "quality.detekt"
    const val UNUSED_IMPORT = "quality.unused-import"
    const val WILDCARD_IMPORT = "quality.wildcard-import"
    const val SUPPRESSION_REASON = "quality.suppression-reason"
    const val INLINE_STONECUTTER = "quality.inline-stonecutter"

    const val RAW_GRAPHICS_CALL = "RawGraphicsCall"
    const val RAW_INPUT_CONSTANT = "RawInputConstant"
    const val NON_DAEMON_THREAD = "NonDaemonThread"

    const val RESOURCES = "/org/polyfrost/gradle/quality"
    private const val MIXIN_RULES = "$RESOURCES/mixin-lint-rules.json"

    private val errorProne = listOf(
        Rule(
            "UnnecessarilyFullyQualified",
            ERRORPRONE,
            Severity.ERROR,
            "A type is written with its full package name where a plain import would do.",
            "Import the type and use its simple name. On a name clash, import the most used one and leave the rest qualified.",
        ),
        Rule(
            "MissingOverride",
            ERRORPRONE,
            Severity.ERROR,
            "A method overrides or implements a supertype method without @Override.",
            "Add @Override. In a @Mixin class, only do this for interface methods the mixin adds.",
        ),
        Rule(
            "UnusedVariable",
            ERRORPRONE,
            Severity.ERROR,
            "A local, private field or private method parameter is never read.",
            "Delete it, or rename it to start with 'unused' when it must stay for a signature.",
        ),
        Rule(
            "UnusedMethod",
            ERRORPRONE,
            Severity.ERROR,
            "A private method is never called.",
            "Delete the method, or call it where it was meant to be used.",
        ),
        Rule(
            "ReferenceEquality",
            ERRORPRONE,
            Severity.ERROR,
            "Objects that define equals() are compared with == or !=.",
            "Use equals() or Objects.equals(). Keep == only for identity checks, and say so with @SuppressWarnings(\"ReferenceEquality\").",
        ),
        Rule(
            "DefaultCharset",
            ERRORPRONE,
            Severity.ERROR,
            "Text is read or written with the platform charset.",
            "Pass StandardCharsets.UTF_8 explicitly.",
        ),
        Rule(
            "StringCaseLocaleUsage",
            ERRORPRONE,
            Severity.ERROR,
            "toLowerCase()/toUpperCase() without a Locale breaks for players with a Turkish or similar system locale.",
            "Pass Locale.ROOT, e.g. name.toLowerCase(Locale.ROOT).",
        ),
        Rule(
            "NullAway",
            ERRORPRONE,
            Severity.ERROR,
            "A value that may be null is used as non-null.",
            "Check for null first, or mark the type with org.jspecify.annotations.Nullable when null is allowed there.",
        ),
    )

    private val compilers = listOf(
        Rule(
            JAVAC_WERROR,
            JAVAC,
            Severity.ERROR,
            "javac warnings fail the build.",
            "Fix the warning. For migration only, set polyfrost { lint { javaWarningsAsErrors = false } } or -Ppolyfrost.lint.warnOnly=true.",
        ),
        Rule(
            KOTLINC_WERROR,
            KOTLINC,
            Severity.ERROR,
            "Kotlin compiler warnings fail the build.",
            "Fix the warning. For migration only, set polyfrost { lint { kotlinWarningsAsErrors = false } } or -Ppolyfrost.lint.warnOnly=true.",
        ),
    )

    private val detekt = listOf(
        Rule(
            "ForbiddenMethodCall",
            DETEKT,
            Severity.ERROR,
            "println, print and printStackTrace bypass the game log.",
            "Log through a logger instead, e.g. LoggerFactory.getLogger(\"<modid>\").info(...) or logger.error(\"...\", e).",
        ),
        Rule(
            "ForbiddenMethodCall/jupiter",
            DETEKT,
            Severity.ERROR,
            "Kotlin code calls the Java form of a JUnit assertion that also exists as a Kotlin function.",
            "Import the function of the same name from org.junit.jupiter.api, e.g. assertThrows<IOException> { ... }.",
        ),
        Rule(
            "UnnecessaryFullyQualifiedName",
            DETEKT,
            Severity.ERROR,
            "A Kotlin type or call is written with its full package name where an import would do.",
            "Import it and use the simple name. On a clash, use an import alias: import a.b.Foo as BFoo.",
        ),
        Rule(
            DETEKT_GENERAL,
            DETEKT,
            Severity.ERROR,
            "Detekt found a problem.",
            "Fix the reported issue, or tune the rule in config/detekt/detekt.yml. Existing debt can go in config/detekt/baseline.xml.",
        ),
    )

    private val sources = listOf(
        Rule(
            UNUSED_IMPORT,
            POLYFROST,
            Severity.ERROR,
            "An import is unused on every Minecraft version.",
            "Delete the import line. It is never deleted automatically.",
        ),
        Rule(
            WILDCARD_IMPORT,
            POLYFROST,
            Severity.ERROR,
            "Wildcard imports are not allowed.",
            "Import each name on its own line.",
        ),
        Rule(
            SUPPRESSION_REASON,
            POLYFROST,
            Severity.ERROR,
            "A suppression has no comment saying why.",
            "Change the code so the suppression is not needed, or put a short comment on the line above it or at the end of its line.",
        ),
        Rule(
            INLINE_STONECUTTER,
            POLYFROST,
            Severity.ERROR,
            "A Stonecutter comment is in the middle of a line.",
            "Put a replacement (//~) on the line above, or split the code into a condition over several lines.",
        ),
    )

    private val code = listOf(
        Rule(
            RAW_GRAPHICS_CALL,
            POLYFROST,
            Severity.ERROR,
            "An OpenGL or Vulkan call does what Minecraft's own renderer can do.",
            "Use RenderSystem.getDevice() and its command encoder, or GlStateManager on versions without them.",
        ),
        Rule(
            RAW_INPUT_CONSTANT,
            POLYFROST,
            Severity.ERROR,
            "A GLFW or SDL constant is used where InputConstants has the same one.",
            "Use the constant from com.mojang.blaze3d.platform.InputConstants, which works on every version since 1.21.1.",
        ),
        Rule(
            NON_DAEMON_THREAD,
            POLYFROST,
            Severity.ERROR,
            "A thread that is not a daemon can keep the game's process running after the game closes.",
            "Set isDaemon = true before the thread starts, or pass a ThreadFactory that does.",
        ),
    )

    val mixinLint: List<Rule> by lazy {
        val text = QualityRules::class.java.getResourceAsStream(MIXIN_RULES)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("The polyfrost-gradle jar is missing $MIXIN_RULES. Rebuild or reinstall the plugin.")
        JsonParser.parseString(text).asJsonArray.map { element ->
            val o = element.asJsonObject
            Rule(o["id"].asString, MIXIN_LINT, Severity.valueOf(o["severity"].asString), o["summary"].asString, o["fix"].asString)
        }
    }

    val all: List<Rule> by lazy { errorProne + mixinLint + compilers + detekt + sources + code }
}
