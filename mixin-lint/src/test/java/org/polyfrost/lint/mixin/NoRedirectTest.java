package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class NoRedirectTest {
    private final CompilationTestHelper helper = Sources.helper(NoRedirect.class, getClass());

    @Test
    void flagsRedirect() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: Use @WrapOperation instead
                  @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$skip(Target self) {}
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsWrapOperation() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$wrap(Target self, Operation<Void> original) {
                    original.call(self);
                  }
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
