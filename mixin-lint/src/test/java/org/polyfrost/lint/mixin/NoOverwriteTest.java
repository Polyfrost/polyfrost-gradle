package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class NoOverwriteTest {
    private final CompilationTestHelper helper = Sources.helper(NoOverwrite.class, getClass());

    @Test
    void flagsOverwrite() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: Use @WrapMethod instead
                  @Overwrite
                  public String name() { return "b"; }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsWrapMethod() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @WrapMethod(method = "name")
                  private String testmod$name(Operation<String> original) {
                    return original.call() + "b";
                  }
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
