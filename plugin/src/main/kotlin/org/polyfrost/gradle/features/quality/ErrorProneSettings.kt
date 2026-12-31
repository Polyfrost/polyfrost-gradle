package org.polyfrost.gradle.features.quality

import org.gradle.api.GradleException

object ErrorProneSettings {
    val extraChecks: List<String> = listOf(
        "UnnecessarilyFullyQualified",
        "MissingOverride",
        UNUSED_VARIABLE,
        "UnusedMethod",
        "ReferenceEquality",
        "DefaultCharset",
        "StringCaseLocaleUsage",
        "NullAway",
    )

    val disabledChecks: List<String> = listOf(
        "DoNotCallSuggester",
    )

    val mixinHandlerAnnotations: List<String> = listOf(
        "org.spongepowered.asm.mixin.Overwrite",
        "org.spongepowered.asm.mixin.injection.Inject",
        "org.spongepowered.asm.mixin.injection.ModifyArg",
        "org.spongepowered.asm.mixin.injection.ModifyArgs",
        "org.spongepowered.asm.mixin.injection.ModifyConstant",
        "org.spongepowered.asm.mixin.injection.ModifyVariable",
        "org.spongepowered.asm.mixin.injection.Redirect",
        "com.llamalad7.mixinextras.injector.ModifyExpressionValue",
        "com.llamalad7.mixinextras.injector.ModifyReceiver",
        "com.llamalad7.mixinextras.injector.ModifyReturnValue",
        "com.llamalad7.mixinextras.injector.WrapWithCondition",
        "com.llamalad7.mixinextras.injector.v2.WrapWithCondition",
        "com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod",
        "com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation",
    )

    val reflectiveHandlerAnnotations: List<String> = listOf(
        "org.polyfrost.oneconfig.api.commands.v1.factories.annotated.Handler",
        "org.polyfrost.oneconfig.api.config.v1.annotations.Button",
        "org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe",
    )

    private const val UNUSED_VARIABLE = "UnusedVariable"
    private const val SHADOW = "org.spongepowered.asm.mixin.Shadow"

    const val ERROR = "ERROR"
    const val WARN = "WARN"
    const val OFF = "OFF"

    fun severities(errors: Set<String>, warnings: Set<String>, disabled: Set<String>): Map<String, String> {
        val lists = listOf("error" to errors, "warn" to warnings, "disable" to disabled)
        for ((i, first) in lists.withIndex()) {
            for (second in lists.drop(i + 1)) {
                val clash = first.second.intersect(second.second).sorted().firstOrNull() ?: continue
                throw GradleException(
                    "polyfrost { lint { ... } } lists $clash under both ${first.first}(...) and ${second.first}(...). " +
                        "Keep it in only one of them.",
                )
            }
        }
        val result = linkedMapOf<String, String>()
        disabledChecks.forEach { result[it] = OFF }
        extraChecks.forEach { result[it] = ERROR }
        errors.forEach { result[it] = ERROR }
        warnings.forEach { result[it] = WARN }
        disabled.forEach { result[it] = OFF }
        return result
    }

    fun args(
        modId: String?,
        mcVersion: String?,
        loader: String?,
        errors: Set<String>,
        warnings: Set<String>,
        disabled: Set<String>,
        nullSafePackages: Set<String>,
        javaPackages: Set<String>,
        noMixinPackages: Set<String>,
        allowMixinPackages: Set<String>,
        warnOnly: Boolean,
    ): List<String> = buildList {
        severities(errors, warnings, disabled).forEach { (check, severity) ->
            if (check == UNUSED_VARIABLE) {
                // mixin-lint runs it instead, to leave out @Shadow fields that a mixin only writes
                add("-Xep:$check:$OFF")
                add("-Xep:MixinUnusedVariable:$severity")
            } else {
                add("-Xep:$check:$severity")
            }
        }
        val handlers = (mixinHandlerAnnotations + reflectiveHandlerAnnotations).joinToString(",")
        add("-XepOpt:UnusedMethod:ExemptingMethodAnnotations=$handlers")
        add("-XepOpt:Unused:methodAnnotationsExemptingParameters=$handlers,$SHADOW")
        if (modId != null) add("-XepOpt:Polyfrost:ModId=$modId")
        if (mcVersion != null) add("-XepOpt:Polyfrost:McVersion=$mcVersion")
        if (loader != null) add("-XepOpt:Polyfrost:Loader=$loader")
        if (javaPackages.isNotEmpty()) add("-XepOpt:Polyfrost:JavaPackages=${javaPackages.joinToString(",")}")
        if (noMixinPackages.isNotEmpty()) add("-XepOpt:Polyfrost:NoMixinPackages=${noMixinPackages.joinToString(",")}")
        if (allowMixinPackages.isNotEmpty()) add("-XepOpt:Polyfrost:AllowMixinPackages=${allowMixinPackages.joinToString(",")}")
        // NullAway refuses to start without either of these
        if (nullSafePackages.isEmpty()) {
            add("-XepOpt:NullAway:OnlyNullMarked=true")
        } else {
            add("-XepOpt:NullAway:AnnotatedPackages=${nullSafePackages.joinToString(",")}")
        }
        // reads the null annotations of code outside those packages, such as Minecraft before 1.21.11
        add("-XepOpt:NullAway:AcknowledgeRestrictiveAnnotations=true")
        add("-XepOpt:NullAway:TreatGeneratedAsUnannotated=true")
        add("-XepOpt:NullAway:ExcludedFieldAnnotations=$SHADOW")
        if (warnOnly) add("-XepAllErrorsAsWarnings")
    }
}
