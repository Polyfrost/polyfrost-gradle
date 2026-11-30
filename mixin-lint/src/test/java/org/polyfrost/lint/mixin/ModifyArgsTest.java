package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class ModifyArgsTest {
    private final CompilationTestHelper helper = Sources.helper(ModifyArgs.class, getClass());

    @Test
    void flagsModifyArgsAsWarning() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: one @ModifyArg per argument
                  @ModifyArgs(method = "step", at = @At(value = "INVOKE", target = "Ltest/Target;move(II)V"))
                  private void testmod$move(Args args) {
                    args.set(0, 3);
                  }
                }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void allowsModifyArg() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @ModifyArg(method = "step", at = @At(value = "INVOKE", target = "Ltest/Target;move(II)V"), index = 0)
                  private int testmod$dx(int dx) {
                    return 3;
                  }
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
