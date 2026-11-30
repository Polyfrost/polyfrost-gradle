package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class AllowInjectorReasonTest {
    private final CompilationTestHelper helper = Sources.helper(AllowInjectorReason.class, getClass());

    @Test
    void flagsBlankReasons() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  private static final String NONE = "";
                  // BUG: Diagnostic contains: needs a reason
                  @AllowInjector(reason = "")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$a(Target self) {}
                  // BUG: Diagnostic contains: needs a reason
                  @AllowInjector(reason = "   ")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$b(Target self) {}
                  // BUG: Diagnostic contains: needs a reason
                  @AllowInjector(reason = NONE)
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$c(Target self) {}
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsRealReason() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @AllowInjector(reason = "The call must not run at all on this target")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$a(Target self) {}
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void isNotSuppressedByAllowInjectorOrSuppressWarnings() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @AllowInjector(reason = "Outer reason")
                @SuppressWarnings("AllowInjectorReason")
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @SuppressWarnings({"AllowInjectorReason", "all"})
                  // BUG: Diagnostic contains: needs a reason
                  @AllowInjector(reason = "")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$a(Target self) {}
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }
}
