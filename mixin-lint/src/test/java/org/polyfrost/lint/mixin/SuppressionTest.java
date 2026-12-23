package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.google.errorprone.bugpatterns.BugChecker;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SuppressionTest {
    private static final String MOD_ID = "-XepOpt:Polyfrost:ModId=testmod";
    private static final String MC_VERSION = "-XepOpt:Polyfrost:McVersion=1.21.11";
    private static final String BUG = "// BUG: Diagnostic contains:";

    static Stream<Arguments> violations() {
        return Stream.of(
                Arguments.of(NoRedirect.class, "Redirect", """
                        @Redirect(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                        private void testmod$skip(Target self) {}
                        """),
                Arguments.of(NoOverwrite.class, "Overwrite", """
                        @Overwrite
                        public String name() { return "b"; }
                        """),
                Arguments.of(NoModifyConstant.class, "ModifyConstant", """
                        @ModifyConstant(method = "compute", constant = @Constant(intValue = 5))
                        private int testmod$five(int original) { return original; }
                        """),
                Arguments.of(CancellableInject.class, "CancellableInject", """
                        @Inject(method = "run", at = @At("HEAD"), cancellable = true)
                        private void testmod$skip(CallbackInfo ci) { ci.cancel(); }
                        """),
                Arguments.of(ModifyArgs.class, "ModifyArgs", """
                        @ModifyArgs(method = "step", at = @At(value = "INVOKE", target = "Ltest/Target;move(II)V"))
                        private void testmod$move(Args args) {}
                        """),
                Arguments.of(MixinMemberPrefix.class, "MixinMemberPrefix", """
                        @Inject(method = "run", at = @At("HEAD"))
                        private void onRun(CallbackInfo ci) {}
                        """),
                Arguments.of(OriginalCall.class, "OriginalCall", """
                        @WrapMethod(method = "compute")
                        private int testmod$never(int x, Operation<Integer> original) { return x; }
                        """),
                Arguments.of(NamedLocalOnObfuscated.class, "NamedLocalOnObfuscated", """
                        @ModifyVariable(method = "compute", at = @At("TAIL"), name = "y")
                        private int testmod$y(int y) { return y; }
                        """),
                Arguments.of(LocalArgument.class, "LocalArgument", """
                        @WrapOperation(method = "twice", at = @At(value = "INVOKE", target = "Ltest/Target;compute(I)I"))
                        private int testmod$twice(Target self, int x, Operation<Integer> original, @Local(argsOnly = true) int arg) {
                          return original.call(self, x);
                        }
                        """),
                Arguments.of(MixinOverride.class, "MixinOverride", """
                        @Override
                        public void render() {}
                        """));
    }

    private static CompilationTestHelper helper(Class<? extends BugChecker> checker) {
        return Sources.helper(checker, SuppressionTest.class).setArgs(MOD_ID, MC_VERSION);
    }

    private static String[] source(String classAnnotation, String memberAnnotation, String member) {
        return Sources.mixin(classAnnotation + "\n@Mixin(Target.class)\nabstract class TargetMixin extends Parent {\n"
                + memberAnnotation + "\n" + member.strip().replace("\n", " ") + "\n}\n");
    }

    @ParameterizedTest
    @MethodSource("violations")
    void isReportedWithoutSuppression(Class<? extends BugChecker> checker, String allow, String member) {
        helper(checker)
                .addSourceLines("test/TargetMixin.java", source("", BUG, member))
                .doTest();
    }

    @ParameterizedTest
    @MethodSource("violations")
    void itsOwnAllowInjectorSuppresses(Class<? extends BugChecker> checker, String allow, String member) {
        helper(checker)
                .addSourceLines("test/TargetMixin.java",
                        source("", "@AllowInjector." + allow + "(reason = \"Needed for this test\")", member))
                .expectNoDiagnostics()
                .doTest();
    }

    @ParameterizedTest
    @MethodSource("violations")
    void anotherChecksAllowInjectorDoesNotSuppress(Class<? extends BugChecker> checker, String allow, String member) {
        String other = allow.equals("Redirect") ? "Overwrite" : "Redirect";
        helper(checker)
                .addSourceLines("test/TargetMixin.java",
                        source("", "@AllowInjector." + other + "(reason = \"Needed for this test\")\n" + BUG, member))
                .doTest();
    }

    @ParameterizedTest
    @MethodSource("violations")
    void suppressWarningsDoesNotSuppress(Class<? extends BugChecker> checker, String allow, String member) {
        String name = checker.getSimpleName();
        helper(checker)
                .addSourceLines("test/TargetMixin.java", source(
                        "@SuppressWarnings({\"" + name + "\", \"all\"})",
                        "@SuppressWarnings({\"" + name + "\", \"all\"})\n" + BUG,
                        member))
                .doTest();
    }

    @Test
    void allowInjectorOnAFieldSuppresses() {
        helper(MixinMemberPrefix.class)
                .addSourceLines("test/TargetMixin.java", source("", "@AllowInjector.MixinMemberPrefix(reason = \"Needed for this test\")",
                        "private int counter;\n"))
                .expectNoDiagnostics()
                .doTest();
    }
}
