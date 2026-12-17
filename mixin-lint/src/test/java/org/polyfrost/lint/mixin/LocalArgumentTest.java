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
        helper.addSourceLines("test/TargetMixin.java", mixin(COMPUTE + """
                  private int testmod$byType(int original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local int x) { return original; }
                """ + COMPUTE + """
                  private int testmod$argsOnly(int original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local(argsOnly = true) int x) { return original; }
                """ + COMPUTE + """
                  private int testmod$ordinal(int original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local(ordinal = 0) int x) { return original; }
                """ + COMPUTE + """
                  private int testmod$index(int original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local(index = 1) int x) { return original; }
                """ + TWICE + """
                  private int testmod$wrap(Target self, int x, Operation<Integer> original,
                      // BUG: Diagnostic contains: enclosing method
                      @Local int arg) { return original.call(self, x); }
                """))
                .doTest();
    }

    @Test
    void allowsRealLocalsRefsAndOtherInjectors() {
        helper.addSourceLines("test/TargetMixin.java", mixin(COMPUTE + """
                  private int testmod$second(int original, @Local(ordinal = 1) int y) { return original; }
                """ + COMPUTE + """
                  private int testmod$slot(int original, @Local(index = 2) int y) { return original; }
                """ + COMPUTE + """
                  private int testmod$ref(int original, @Local LocalIntRef x) { return original; }
                """ + COMPUTE + """
                  private int testmod$string(int original, @Local String text) { return original; }
                """ + COMPUTE + """
                  private int testmod$trailing(int original, int x) { return original; }
                  @Inject(method = "compute", at = @At("TAIL"))
                  private void testmod$inject(CallbackInfoReturnable<Integer> cir, @Local(argsOnly = true) int x) {}
                  @ModifyExpressionValue(method = "doesNotExist", at = @At(value = "CONSTANT", args = "intValue=5"))
                  private int testmod$unknown(int original, @Local int x) { return original; }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
