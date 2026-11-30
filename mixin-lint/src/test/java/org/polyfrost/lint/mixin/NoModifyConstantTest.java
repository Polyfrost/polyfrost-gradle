package org.polyfrost.lint.mixin;

import com.google.errorprone.BugCheckerRefactoringTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class NoModifyConstantTest {
    private static final String IMPORTS = """
            package test;
            import org.spongepowered.asm.mixin.Mixin;
            import org.spongepowered.asm.mixin.injection.Constant;
            import org.spongepowered.asm.mixin.injection.ModifyConstant;
            """;

    private static final String FIXED_IMPORTS = """
            package test;
            import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
            import org.spongepowered.asm.mixin.Mixin;
            import org.spongepowered.asm.mixin.injection.At;
            """;

    private BugCheckerRefactoringTestHelper refactoring() {
        return BugCheckerRefactoringTestHelper.newInstance(NoModifyConstant.class, getClass())
                .setArgs("-proc:none")
                .addInputLines("test/Target.java", Sources.TARGET)
                .expectUnchanged()
                .addInputLines("test/Parent.java", Sources.PARENT)
                .expectUnchanged();
    }

    @Test
    void flagsModifyConstant() {
        Sources.helper(NoModifyConstant.class, getClass())
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: @ModifyExpressionValue
                  @ModifyConstant(method = "compute", constant = @Constant(intValue = 5))
                  private int testmod$five(int original) { return original * 2; }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsModifyExpressionValue() {
        Sources.helper(NoModifyConstant.class, getClass())
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @ModifyExpressionValue(method = "compute", at = @At(value = "CONSTANT", args = "intValue=5"))
                  private int testmod$five(int original) { return original * 2; }
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void rewritesAnIntConstant() {
        refactoring()
                .addInputLines("test/TargetMixin.java", Sources.lines(IMPORTS + """
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @ModifyConstant(method = "compute", constant = @Constant(intValue = 5))
                  private int testmod$five(int original) { return original * 2; }
                }
                """))
                .addOutputLines("test/TargetMixin.java", Sources.lines(FIXED_IMPORTS + """
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @ModifyExpressionValue(method = "compute", at = @At(value = "CONSTANT", args = "intValue=5"))
                  private int testmod$five(int original) { return original * 2; }
                }
                """))
                .doTest();
    }

    @Test
    void rewritesOrdinalsSlicesAndOtherValueKinds() {
        refactoring()
                .addInputLines("test/TargetMixin.java", Sources.lines(IMPORTS + """
                @Mixin(Target.class)
                abstract class TargetMixin {
                  private static final long BIG = 0x10L;
                  @ModifyConstant(method = "compute", constant = @Constant(floatValue = 0.5F, ordinal = 1, slice = "s"))
                  private float testmod$half(float original) { return original; }
                  @ModifyConstant(method = {"compute", "twice"}, constant = @Constant(longValue = BIG), require = 0)
                  private long testmod$big(long original) { return original; }
                  @ModifyConstant(method = "name", constant = @Constant(stringValue = "a\\"b"))
                  private String testmod$name(String original) { return original; }
                  @ModifyConstant(method = "compute", constant = {@Constant(intValue = 5), @Constant(doubleValue = 2.0)}, allow = 2)
                  private int testmod$many(int original) { return original; }
                  @ModifyConstant(method = "name", constant = @Constant(nullValue = true))
                  private Object testmod$none(Object original) { return original; }
                }
                """))
                .addOutputLines("test/TargetMixin.java", Sources.lines(FIXED_IMPORTS + """
                @Mixin(Target.class)
                abstract class TargetMixin {
                  private static final long BIG = 0x10L;
                  @ModifyExpressionValue(method = "compute", at = @At(value = "CONSTANT", args = "floatValue=0.5", ordinal = 1, slice = "s"))
                  private float testmod$half(float original) { return original; }
                  @ModifyExpressionValue(method = {"compute", "twice"}, at = @At(value = "CONSTANT", args = "longValue=16"), require = 0)
                  private long testmod$big(long original) { return original; }
                  @ModifyExpressionValue(method = "name", at = @At(value = "CONSTANT", args = "stringValue=a\\"b"))
                  private String testmod$name(String original) { return original; }
                  @ModifyExpressionValue(method = "compute", at = {@At(value = "CONSTANT", args = "intValue=5"), @At(value = "CONSTANT", args = "doubleValue=2.0")}, allow = 2)
                  private int testmod$many(int original) { return original; }
                  @ModifyExpressionValue(method = "name", at = @At(value = "CONSTANT", args = "nullValue=true"))
                  private Object testmod$none(Object original) { return original; }
                }
                """))
                .doTest();
    }

    @Test
    void keepsImportsStillInUseAndSkipsCasesThatAreNotMechanical() {
        refactoring()
                .addInputLines("test/TargetMixin.java", Sources.lines(IMPORTS + """
                import com.llamalad7.mixinextras.sugar.Local;
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @ModifyConstant(method = "compute", constant = @Constant(intValue = 5))
                  private int testmod$five(int original, @Local(argsOnly = true) int x) { return original * x; }
                  @ModifyConstant(method = "compute", constant = @Constant(intValue = 2))
                  private int testmod$captured(int original, int x) { return original * x; }
                  @ModifyConstant(method = "name", constant = @Constant(classValue = String.class))
                  private Object testmod$type(Object original) { return original; }
                  @ModifyConstant(method = "compute", constant = @Constant(intValue = 0, expandZeroConditions = Constant.Condition.GREATER_THAN_ZERO))
                  private int testmod$zero(int original) { return original; }
                }
                """))
                .addOutputLines("test/TargetMixin.java", Sources.lines("""
                package test;
                import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
                import com.llamalad7.mixinextras.sugar.Local;
                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.injection.At;
                import org.spongepowered.asm.mixin.injection.Constant;
                import org.spongepowered.asm.mixin.injection.ModifyConstant;
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @ModifyExpressionValue(method = "compute", at = @At(value = "CONSTANT", args = "intValue=5"))
                  private int testmod$five(int original, @Local(argsOnly = true) int x) { return original * x; }
                  @ModifyConstant(method = "compute", constant = @Constant(intValue = 2))
                  private int testmod$captured(int original, int x) { return original * x; }
                  @ModifyConstant(method = "name", constant = @Constant(classValue = String.class))
                  private Object testmod$type(Object original) { return original; }
                  @ModifyConstant(method = "compute", constant = @Constant(intValue = 0, expandZeroConditions = Constant.Condition.GREATER_THAN_ZERO))
                  private int testmod$zero(int original) { return original; }
                }
                """))
                .doTest();
    }
}
