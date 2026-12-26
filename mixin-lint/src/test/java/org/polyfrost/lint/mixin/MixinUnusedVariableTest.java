package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import org.junit.jupiter.api.Test;

class MixinUnusedVariableTest {
    private final CompilationTestHelper helper = CompilationTestHelper.newInstance(MixinUnusedVariable.class, getClass())
            .addSourceLines("test/Parent.java", Sources.PARENT)
            .addSourceLines("test/Target.java", Sources.TARGET)
            .matchAllDiagnostics();

    @Test
    void allowsShadowFieldsThatAreOnlyWritten() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Shadow private int plain;
                  @Shadow private boolean qualified;
                  @Shadow private static long shared;
                  void reset(TargetMixin other) {
                    plain = 1;
                    other.qualified = true;
                    TargetMixin.shared = 2;
                  }
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void flagsEverythingElseThatIsUnused() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: [UnusedVariable] The field 'untouched' is never read
                  @Shadow private int untouched;
                  // BUG: Diagnostic contains: [UnusedVariable] The field 'mod$own' is never read
                  @Unique private int mod$own;
                  @SuppressWarnings("UnusedVariable") @Unique private int mod$allowed;
                  void reset() {
                    mod$own = 1;
                    // BUG: Diagnostic contains: [UnusedVariable] The local variable 'untouched' is never read
                    int untouched = 2;
                  }
                }
                """))
                .doTest();
    }
}
