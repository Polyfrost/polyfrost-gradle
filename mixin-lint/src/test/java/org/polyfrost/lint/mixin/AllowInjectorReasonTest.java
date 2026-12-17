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
                  @AllowInjector.Redirect(reason = "")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$a(Target self) {}
                  // BUG: Diagnostic contains: needs a reason
                  @AllowInjector.Redirect(reason = "   ")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$b(Target self) {}
                  // BUG: Diagnostic contains: needs a reason
                  @AllowInjector.Redirect(reason = NONE)
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$c(Target self) {}
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void flagsReasonsOverTheLimit() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: 101 characters
                  @AllowInjector.Redirect(reason = "%s")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$a(Target self) {}
                  @AllowInjector.Redirect(reason = "%s")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$b(Target self) {}
                }
                """.formatted("x".repeat(101), "x".repeat(100))))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void rejectsAllocationAsAReasonToCancel() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: inline$
                  @AllowInjector.CancellableInject(reason = "Runs every frame, where a wrap would allocate")
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$a(CallbackInfo ci) { ci.cancel(); }
                  @AllowInjector.Redirect(reason = "A wrap would allocate on every call")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$b(Target self) {}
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
                  @AllowInjector.Redirect(reason = "The call must not run at all on this target")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$a(Target self) {}
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void isNotSuppressedBySuppressWarnings() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @SuppressWarnings("AllowInjectorReason")
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @SuppressWarnings({"AllowInjectorReason", "all"})
                  // BUG: Diagnostic contains: needs a reason
                  @AllowInjector.Redirect(reason = "")
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$a(Target self) {}
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }
}
