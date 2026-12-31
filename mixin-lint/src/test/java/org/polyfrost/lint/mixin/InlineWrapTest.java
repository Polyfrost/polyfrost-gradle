package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class InlineWrapTest {
    private static final String WRAP =
            "  @WrapOperation(method = \"twice\", at = @At(value = \"INVOKE\", target = \"Ltest/Target;compute(I)I\"))\n";

    private final CompilationTestHelper helper = Sources.helper(InlineWrap.class, getClass());

    private static String[] mixin(String members) {
        return Sources.mixin("@Mixin(Target.class)\nabstract class TargetMixin {\n" + members + "}\n");
    }

    @Test
    void allowsHandlersOperationInlinerCanInline() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$inline$once(Target self, int x, Operation<Integer> original) {
                    int y = x > 0 ? x : 0;
                    return original.call(self, y) * 2;
                  }
                  @WrapMethod(method = "compute")
                  private int testmod$inline$method(int x, Operation<Integer> original) {
                    return original.call(x);
                  }
                """ + WRAP + """
                  private int testmod$plain(Target self, int x, Operation<Integer> original) {
                    return x > 0 ? original.call(self, x) : original.call(self, 0);
                  }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void flagsHandlersOperationInlinerSkips() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  // BUG: Diagnostic contains: exactly once
                  private int testmod$inline$branches(Target self, int x, Operation<Integer> original) {
                    if (x > 0) return original.call(self, x);
                    return original.call(self, 0);
                  }
                """ + WRAP + """
                  // BUG: Diagnostic contains: exactly once
                  private int testmod$inline$captured(Target self, int x, Operation<Integer> original) {
                    Supplier<Integer> call = () -> original.call(self, x);
                    return call.get();
                  }
                """ + WRAP + """
                  // BUG: Diagnostic contains: exactly once
                  private int testmod$inline$loop(Target self, int x, Operation<Integer> original) {
                    int sum = 0;
                    for (int i = 0; i < x; i++) sum += original.call(self, i);
                    return sum;
                  }
                  @ModifyReturnValue(method = "compute", at = @At("RETURN"))
                  // BUG: Diagnostic contains: no Operation
                  private int testmod$inline$plain(int original) {
                    return original + 1;
                  }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void flagsWrapsOfAnythingButMethodCalls() {
        helper.addSourceLines("test/TargetMixin.java", mixin("""
                  @WrapOperation(method = "twice", at = @At(value = "FIELD", target = "Ltest/Target;count:I"))
                  // BUG: Diagnostic contains: only inlines wrapped method calls
                  private int testmod$inline$field(Target self, Operation<Integer> original) {
                    return original.call(self);
                  }
                  @WrapOperation(method = "twice", at = {@At(value = "NEW", target = "test/Target")})
                  // BUG: Diagnostic contains: only inlines wrapped method calls
                  private Target testmod$inline$constructor(Operation<Target> original) {
                    return original.call();
                  }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }
}
