package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import org.junit.jupiter.api.Test;

class LocalArgumentTest {
    private static final String COMPUTE =
            "  @ModifyExpressionValue(method = \"compute\", at = @At(value = \"CONSTANT\", args = \"intValue=5\"))\n";
    private static final String TWICE =
            "  @WrapOperation(method = \"twice\", at = @At(value = \"INVOKE\", target = \"Ltest/Target;compute(I)I\"))\n";

    private final CompilationTestHelper helper = Sources.helper(LocalArgument.class, getClass());

    private static String[] mixin(String members) {
        return Sources.mixin("import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;\n"
                + "@Mixin(Target.class)\nabstract class TargetMixin {\n" + members + "}\n");
    }

    @Test
    void flagsLocalsThatCaptureAnEnclosingParameter() {
        helper.addSourceLines("test/TargetMixin.java", mixin(TWICE + """
                  private int testmod$byType(Target self, int x, Operation<Integer> original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local int arg) { return original.call(self, x); }
                """ + TWICE + """
                  private int testmod$argsOnly(Target self, int x, Operation<Integer> original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local(argsOnly = true) int arg) { return original.call(self, x); }
                """ + TWICE + """
                  private int testmod$ordinal(Target self, int x, Operation<Integer> original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local(ordinal = 0) int arg) { return original.call(self, x); }
                """ + TWICE + """
                  private int testmod$index(Target self, int x, Operation<Integer> original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local(index = 1) int arg) { return original.call(self, x); }
                """))
                .doTest();
    }

    @Test
    void allowsRealLocalsRefsAndOtherInjectors() {
        helper.addSourceLines("test/TargetMixin.java", mixin(TWICE + """
                  private int testmod$second(Target self, int x, Operation<Integer> original,
                      @Local(ordinal = 1) int y) { return original.call(self, x); }
                """ + TWICE + """
                  private int testmod$slot(Target self, int x, Operation<Integer> original,
                      @Local(index = 2) int y) { return original.call(self, x); }
                """ + TWICE + """
                  private int testmod$ref(Target self, int x, Operation<Integer> original,
                      @Local LocalIntRef arg) { return original.call(self, x); }
                """ + TWICE + """
                  private int testmod$string(Target self, int x, Operation<Integer> original,
                      @Local String text) { return original.call(self, x); }
                """ + TWICE + """
                  private int testmod$trailing(Target self, int x, Operation<Integer> original, int arg) {
                    return original.call(self, x);
                  }
                """ + COMPUTE + """
                  private int testmod$plainLoad(int original, @Local(argsOnly = true) int x) { return original; }
                  @Inject(method = "compute", at = @At("TAIL"))
                  private void testmod$inject(CallbackInfoReturnable<Integer> cir, @Local(argsOnly = true) int x) {}
                  @WrapOperation(method = "doesNotExist", at = @At(value = "INVOKE", target = "Ltest/Target;compute(I)I"))
                  private int testmod$unknown(Target self, int x, Operation<Integer> original, @Local int arg) {
                    return original.call(self, x);
                  }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
