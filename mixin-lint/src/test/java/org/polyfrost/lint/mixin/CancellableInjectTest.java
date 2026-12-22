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
                  // BUG: Diagnostic contains: replaces the whole method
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
                  // BUG: Diagnostic contains: replaces the whole method
                  @Inject(method = "compute", at = @At(value = "HEAD"), cancellable = true)
                  private void testmod$replace(int x, CallbackInfoReturnable<Integer> cir) {
                    int doubled = x * 2;
                    {
                      cir.setReturnValue(doubled);
                    }
                  }
                  // BUG: Diagnostic contains: replaces the whole method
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
    void allowsConditionalCancelsAtHead() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Shadow
                  public int value;
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$maybe(CallbackInfo ci) {
                    if (value > 0) ci.cancel();
                  }
                  @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                  private void testmod$early(CallbackInfo ci) {
                    if (value > 0) return;
                    ci.cancel();
                  }
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void midMethodCancelIsAWarning() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: stops the rest of the method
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
                      // BUG: Diagnostic contains: stops the rest of the method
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
                      // BUG: Diagnostic contains: replaces the whole method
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
                  @Inject(method = "run", at = @At("TAIL"), cancellable = true)
                  private void testmod$tail(CallbackInfo ci) {
                    ci.cancel();
                  }
                }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void configuredWarningDowngradesTheError() {
        helper.setArgs("-Xep:CancellableInject:WARN")
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: replaces the whole method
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
