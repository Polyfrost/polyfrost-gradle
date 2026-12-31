package org.polyfrost.gradle.quality

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.polyfrost.gradle.LintSpec
import org.polyfrost.gradle.features.quality.ErrorProneSettings

class ErrorProneSettingsTest {
    private fun args(
        errors: Set<String> = emptySet(),
        warnings: Set<String> = emptySet(),
        disabled: Set<String> = emptySet(),
        modId: String? = "polysprint",
        javaPackages: Set<String> = emptySet(),
        noMixinPackages: Set<String> = emptySet(),
        allowMixinPackages: Set<String> = emptySet(),
        warnOnly: Boolean = false,
        nullSafePackages: Set<String> = setOf("org.polyfrost", "dev.example"),
    ): List<String> =
        ErrorProneSettings.args(
            modId,
            "1.21.11",
            "fabric",
            errors,
            warnings,
            disabled,
            nullSafePackages,
            javaPackages,
            noMixinPackages,
            allowMixinPackages,
            warnOnly,
        )

    private fun severityFlags(args: List<String>): List<String> = args.filter { it.startsWith("-Xep:") }

    @Test
    fun `defaults turn the extra checks on and DoNotCallSuggester off`() {
        assertEquals(
            listOf(
                "-Xep:DoNotCallSuggester:OFF",
                "-Xep:UnnecessarilyFullyQualified:ERROR",
                "-Xep:MissingOverride:ERROR",
                "-Xep:UnusedVariable:OFF",
                "-Xep:MixinUnusedVariable:ERROR",
                "-Xep:UnusedMethod:ERROR",
                "-Xep:ReferenceEquality:ERROR",
                "-Xep:DefaultCharset:ERROR",
                "-Xep:StringCaseLocaleUsage:ERROR",
                "-Xep:NullAway:ERROR",
            ),
            severityFlags(args()),
        )
    }

    @Test
    fun `without a group NullAway only checks NullMarked code`() {
        assertTrue("-XepOpt:NullAway:AnnotatedPackages=org.polyfrost,dev.example" in args())
        val flags = args(nullSafePackages = emptySet())
        assertTrue("-XepOpt:NullAway:OnlyNullMarked=true" in flags)
        assertFalse(flags.any { "AnnotatedPackages" in it })
    }

    @Test
    fun `defaults never disable all checks`() {
        assertFalse(args().any { it == "-XepDisableAllChecks" })
    }

    @Test
    fun `dsl error warn and disable map to Xep severities`() {
        val flags = severityFlags(
            args(
                errors = setOf("MixinOverride"),
                warnings = setOf("NoRedirect"),
                disabled = setOf("ModifyArgs"),
            ),
        )
        assertTrue("-Xep:MixinOverride:ERROR" in flags)
        assertTrue("-Xep:NoRedirect:WARN" in flags)
        assertTrue("-Xep:ModifyArgs:OFF" in flags)
    }

    @Test
    fun `dsl severities replace the default for the same check`() {
        val flags = severityFlags(args(warnings = setOf("UnusedMethod"), disabled = setOf("ReferenceEquality")))
        assertEquals(1, flags.count { it.startsWith("-Xep:UnusedMethod:") })
        assertTrue("-Xep:UnusedMethod:WARN" in flags)
        assertEquals(listOf("-Xep:ReferenceEquality:OFF"), flags.filter { it.startsWith("-Xep:ReferenceEquality:") })
    }

    @Test
    fun `the severity of UnusedVariable goes to the check that runs it`() {
        val flags = severityFlags(args(warnings = setOf("UnusedVariable")))
        assertEquals(
            listOf("-Xep:UnusedVariable:OFF", "-Xep:MixinUnusedVariable:WARN"),
            flags.filter { "UnusedVariable" in it },
        )
        assertTrue("-Xep:MixinUnusedVariable:OFF" in args(disabled = setOf("UnusedVariable")))
    }

    @Test
    fun `a check in two dsl lists fails with both lists named`() {
        val error = assertThrows<GradleException> { args(errors = setOf("NoRedirect"), disabled = setOf("NoRedirect")) }
        assertEquals(
            "polyfrost { lint { ... } } lists NoRedirect under both error(...) and disable(...). " +
                "Keep it in only one of them.",
            error.message,
        )
    }

    @Test
    fun `mixin handlers and their parameters are exempt from the unused checks`() {
        val all = args()
        val methods = all.single { it.startsWith("-XepOpt:UnusedMethod:ExemptingMethodAnnotations=") }
        val params = all.single { it.startsWith("-XepOpt:Unused:methodAnnotationsExemptingParameters=") }
        for (flag in listOf(methods, params)) {
            assertTrue("org.spongepowered.asm.mixin.injection.Inject" in flag)
            assertTrue("com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation" in flag)
            assertTrue("com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod" in flag)
            assertTrue("com.llamalad7.mixinextras.injector.ModifyExpressionValue" in flag)
        }
    }

    @Test
    fun `mod id, minecraft version and loader go to mixin lint`() {
        val all = args()
        assertTrue("-XepOpt:Polyfrost:ModId=polysprint" in all)
        assertTrue("-XepOpt:Polyfrost:McVersion=1.21.11" in all)
        assertTrue("-XepOpt:Polyfrost:Loader=fabric" in all)
        assertFalse(args(modId = null).any { it.startsWith("-XepOpt:Polyfrost:ModId") })
    }

    @Test
    fun `listed java packages go to mixin lint`() {
        assertFalse(args().any { it.startsWith("-XepOpt:Polyfrost:JavaPackages") })
        assertTrue("-XepOpt:Polyfrost:JavaPackages=net.minecraftforge,cc.api" in args(javaPackages = setOf("net.minecraftforge", "cc.api")))
    }

    @Test
    fun `packages without mixins go to mixin lint and keep the default when more are added`() {
        assertFalse(args().any { it.startsWith("-XepOpt:Polyfrost:NoMixinPackages") })
        val lint = ProjectBuilder.builder().build().objects.newInstance(LintSpec::class.java)
        lint.noMixinPackages.add("cc.api")
        assertTrue("-XepOpt:Polyfrost:NoMixinPackages=org.polyfrost,cc.api" in args(noMixinPackages = lint.noMixinPackages.get()))
        assertFalse(args().any { it.startsWith("-XepOpt:Polyfrost:AllowMixinPackages") })
        assertTrue("-XepOpt:Polyfrost:AllowMixinPackages=org.polyfrost.bundled" in args(allowMixinPackages = setOf("org.polyfrost.bundled")))
    }

    @Test
    fun `warn only turns every error into a warning`() {
        assertTrue("-XepAllErrorsAsWarnings" in args(warnOnly = true))
        assertFalse("-XepAllErrorsAsWarnings" in args())
    }
}
