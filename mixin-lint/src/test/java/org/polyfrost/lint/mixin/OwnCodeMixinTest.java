package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import org.junit.jupiter.api.Test;

class OwnCodeMixinTest {
    private final CompilationTestHelper helper = Sources.helper(OwnCodeMixin.class, getClass())
            .addSourceLines("org/polyfrost/other/Other.java", """
                    package org.polyfrost.other;
                    public class Other {
                      public static class Nested {}
                    }
                    """);

    @Test
    void flagsMixinsIntoTheListedPackages() {
        helper.setArgs("-XepOpt:Polyfrost:NoMixinPackages=com.example,org.polyfrost")
                .addSourceLines("test/Mixins.java", Sources.mixin("""
                        import org.polyfrost.other.Other;
                        @Mixin({Target.class, Other.Nested.class})
                        // BUG: Diagnostic contains: org.polyfrost.other.Other$Nested
                        abstract class NestedMixin {}
                        @Mixin(targets = "org/polyfrost/absent/Missing")
                        // BUG: Diagnostic contains: org.polyfrost.absent.Missing
                        abstract class StringMixin {}
                        @Mixin(Other.class)
                        // BUG: Diagnostic contains: org.polyfrost.other.Other
                        interface OtherAccessor {}
                        """))
                .doTest();
    }

    @Test
    void allowsOtherTargets() {
        helper.setArgs("-XepOpt:Polyfrost:NoMixinPackages=org.polyfrost")
                .addSourceLines("test/Mixins.java", Sources.mixin("""
                        @Mixin(Target.class)
                        abstract class TargetMixin {}
                        @Mixin(targets = "org.polyfrostish.Lookalike")
                        abstract class LookalikeMixin {}
                        """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void allowsExcludedPackages() {
        helper.setArgs(
                        "-XepOpt:Polyfrost:NoMixinPackages=org.polyfrost",
                        "-XepOpt:Polyfrost:AllowMixinPackages=org.polyfrost.other")
                .addSourceLines("test/Mixins.java", Sources.mixin("""
                        import org.polyfrost.other.Other;
                        @Mixin(Other.class)
                        abstract class OtherMixin {}
                        @Mixin(targets = "org.polyfrost.otherwise.Lookalike")
                        // BUG: Diagnostic contains: org.polyfrost.otherwise.Lookalike
                        abstract class LookalikeMixin {}
                        """))
                .doTest();
    }

    @Test
    void allowsEverythingWithoutAList() {
        helper.addSourceLines("test/OtherMixin.java", Sources.mixin("""
                        import org.polyfrost.other.Other;
                        @Mixin(Other.class)
                        abstract class OtherMixin {}
                        """))
                .expectNoDiagnostics()
                .doTest();
    }
}
