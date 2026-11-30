package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NamedLocalOnObfuscatedTest {
    private static final String NAMED = """
            @Mixin(Target.class)
            abstract class TargetMixin {
              @Inject(method = "compute", at = @At("TAIL"))
              private void testmod$after(int x, CallbackInfoReturnable<Integer> cir,
                  // BUG: Diagnostic contains: ordinal
                  @Local(name = "y") int y) {}
              // BUG: Diagnostic contains: ordinal
              @ModifyVariable(method = "compute", at = @At("TAIL"), name = "y")
              private int testmod$y(int y) { return y; }
            }
            """;

    private final CompilationTestHelper helper = Sources.helper(NamedLocalOnObfuscated.class, getClass());

    @ParameterizedTest
    @ValueSource(strings = {"1.8.9", "1.21.11", "1.21.1"})
    void flagsNamedLocalsOnObfuscatedVersions(String version) {
        helper.setArgs("-XepOpt:Polyfrost:McVersion=" + version)
                .addSourceLines("test/TargetMixin.java", Sources.mixin(NAMED))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @ParameterizedTest
    @ValueSource(strings = {"26.1", "26.3", "26.1.2"})
    void allowsNamedLocalsOnUnobfuscatedVersions(String version) {
        helper.setArgs("-XepOpt:Polyfrost:McVersion=" + version)
                .addSourceLines("test/TargetMixin.java", Sources.mixin(NAMED.replace("// BUG: Diagnostic contains: ordinal", "")))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void skipsWhenTheVersionFlagIsAbsent() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin(NAMED.replace("// BUG: Diagnostic contains: ordinal", "")))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void allowsOrdinalAndArgsOnlyOnObfuscatedVersions() {
        helper.setArgs("-XepOpt:Polyfrost:McVersion=1.21.11")
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Inject(method = "compute", at = @At("TAIL"))
                  private void testmod$after(int x, CallbackInfoReturnable<Integer> cir,
                      @Local(ordinal = 1) int y, @Local(argsOnly = true) int arg, @Local int only) {}
                  @ModifyVariable(method = "compute", at = @At("TAIL"), ordinal = 1)
                  private int testmod$y(int y) { return y; }
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
