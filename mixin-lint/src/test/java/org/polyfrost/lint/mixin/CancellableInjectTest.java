package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class CancellableInjectTest {
    private final CompilationTestHelper helper = Sources.helper(CancellableInject.class, getClass());

    @Test
    void headThatAlwaysCancelsIsAnError() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: Use @WrapMethod instead
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$skip(CallbackInfo ci) {
                    ci.cancel();
                  }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void headThatAlwaysSetsReturnValueIsAnError() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: Use @WrapMethod instead
                  @Inject(method = "compute", at = @At(value = "HEAD"), cancellable = true)
                  private void testmod$replace(int x, CallbackInfoReturnable<Integer> cir) {
                    int doubled = x * 2;
                    {
                      cir.setReturnValue(doubled);
                    }
                  }
                  // BUG: Diagnostic contains: Use @WrapMethod instead
                  @Inject(method = "compute", at = @At("HEAD"), cancellable = true)
                  private void testmod$branches(int x, CallbackInfoReturnable<Integer> cir) {
                    if (x > 0) {
                      cir.setReturnValue(1);
                    } else {
                      cir.setReturnValue(2);
                    }
                  }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void conditionalOrMidMethodCancelIsAWarning() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Shadow
                  public int value;
                  // BUG: Diagnostic contains: Only cancel
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$maybe(CallbackInfo ci) {
                    if (value > 0) ci.cancel();
                  }
                  // BUG: Diagnostic contains: Only cancel
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$early(CallbackInfo ci) {
                    if (value > 0) return;
                    ci.cancel();
                  }
                  // BUG: Diagnostic contains: Only cancel
                  @Inject(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"), cancellable = true)
                  private void testmod$mid(CallbackInfo ci) {
                    ci.cancel();
                  }
                }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void cancellableSugarIsAWarning() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$wrap(Target self, Operation<Void> original,
                      // BUG: Diagnostic contains: Only cancel
                      @Cancellable CallbackInfo ci) {
                    original.call(self);
                    ci.cancel();
                  }
                }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void cancellableSugarOnHeadInjectThatAlwaysCancelsIsAnError() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Inject(method = "run", at = @At("HEAD"))
                  private void testmod$skip(
                      // BUG: Diagnostic contains: Use @WrapMethod instead
                      @Cancellable CallbackInfo ci) {
                    ci.cancel();
                  }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void pointsHotPathsAtInlineWraps() {
        helper.setArgs("-XepOpt:Polyfrost:ModId=test-mod")
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: test_mod$inline$
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$skip(CallbackInfo ci) {
                    ci.cancel();
                  }
                  // BUG: Diagnostic contains: test_mod$inline$
                  @Inject(method = "run", at = @At("TAIL"), cancellable = true)
                  private void testmod$tail(CallbackInfo ci) {
                    ci.cancel();
                  }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void configuredWarningDowngradesTheError() {
        helper.setArgs("-Xep:CancellableInject:WARN")
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: Use @WrapMethod instead
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$skip(CallbackInfo ci) {
                    ci.cancel();
                  }
                }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void allowsInjectionsThatCannotCancel() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Inject(method = "run", at = @At("HEAD"))
                  private void testmod$head(CallbackInfo ci) {}
                  @Inject(method = "run", at = @At("TAIL"), cancellable = false)
                  private void testmod$tail(CallbackInfo ci) {}
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
