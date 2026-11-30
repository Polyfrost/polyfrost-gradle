package org.polyfrost.lint.mixin;

import com.google.errorprone.BugCheckerRefactoringTestHelper;
import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class MixinMemberPrefixTest {
    private static final String MOD_ID = "-XepOpt:Polyfrost:ModId=testmod";

    private final CompilationTestHelper helper = Sources.helper(MixinMemberPrefix.class, getClass());

    @Test
    void flagsAddedFields() {
        helper.setArgs(MOD_ID)
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: Add @Unique and rename it to testmod$counter
                  private int counter;
                  // BUG: Diagnostic contains: Rename it to testmod$named
                  @Unique private int named;
                  // BUG: Diagnostic contains: Add @Unique.
                  private static int testmod$shared;
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void flagsAddedMethodsAndHandlers() {
        helper.setArgs(MOD_ID)
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Inject(method = "run", at = @At("HEAD"))
                  // BUG: Diagnostic contains: Rename it to testmod$onRun
                  private void onRun(CallbackInfo ci) {}
                  // BUG: Diagnostic contains: Add @Unique and rename it to testmod$compute2
                  private int compute2() { return 2; }
                  // BUG: Diagnostic contains: Add @Unique.
                  private static void testmod$util() {}
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void flagsUnprefixedImplementationsOfAddedInterfaces() {
        helper.setArgs(MOD_ID)
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin implements Sized {
                  @Override
                  // BUG: Diagnostic contains: Rename the interface method to testmod$sized
                  public int sized() { return 1; }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void unprefixedAccessorsAreWarnings() {
        helper.setArgs(MOD_ID)
                .addSourceLines("test/TargetAccessor.java", Sources.mixin("""
                @Mixin(Target.class)
                interface TargetAccessor {
                  @Accessor("value")
                  // BUG: Diagnostic contains: testmod$getValue
                  int getValue();
                  @Invoker("helper")
                  // BUG: Diagnostic contains: testmod$callHelper
                  void callHelper();
                  @Accessor("value")
                  int testmod$getValue();
                  @Invoker("helper")
                  void testmod$callHelper();
                }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void allowsCorrectMembers() {
        helper.setArgs(MOD_ID)
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin extends Parent implements Duck, Runnable {
                  @Shadow public int value;
                  @Unique private int testmod$counter;
                  @Unique private int testMod$camel;
                  @Unique private static final int TESTMOD$LIMIT = 3;
                  TargetMixin() {}
                  @Shadow public abstract void helper();
                  @Inject(method = "run", at = @At("HEAD"))
                  private void testmod$onRun(CallbackInfo ci) {}
                  @WrapOperation(method = "run", at = @At(value = "INVOKE", target = "Ltest/Target;helper()V"))
                  private void testmod$wrap(Target self, Operation<Void> original) { original.call(self); }
                  @Unique private int testmod$compute2() { return 2; }
                  @Override public int testmod$size() { return value; }
                  @Override public void render() {}
                  @Override public void run() {}
                  static class Helper {
                    int plain;
                    void go() {}
                  }
                }
                """))
                .addSourceLines("test/Plain.java", Sources.lines("""
                package test;
                class Plain {
                  int plain;
                  void go() {}
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void readsTheModIdFlagAndSkipsWithoutIt() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  private int counter;
                  private void helper2() {}
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void usesTheConfiguredModId() {
        helper.setArgs("-XepOpt:Polyfrost:ModId=other-mod")
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  // BUG: Diagnostic contains: Rename it to other_mod$counter
                  @Unique private int testmod$counter;
                  @Unique private int other_mod$fine;
                }
                """))
                .doTest();
    }

    @Test
    void constantsNeedUniqueButNoPrefix() {
        helper.setArgs(MOD_ID)
                .addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Unique private static final String TARGET = "compute(I)I";
                  @Unique private static final int GL_CONSTANT = 34140;
                  // BUG: Diagnostic contains: Add @Unique.
                  private static final int X = 2;
                  // BUG: Diagnostic contains: Rename it to testmod$NOT_CONSTANT
                  @Unique private static final Object NOT_CONSTANT = new Object();
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void addsUniqueToFieldsAndMethods() {
        BugCheckerRefactoringTestHelper.newInstance(MixinMemberPrefix.class, getClass())
                .setArgs(MOD_ID, "-proc:none")
                .addInputLines("test/Target.java", Sources.TARGET)
                .expectUnchanged()
                .addInputLines("test/Parent.java", Sources.PARENT)
                .expectUnchanged()
                .addInputLines("test/TargetMixin.java", Sources.lines("""
                package test;
                import org.spongepowered.asm.mixin.Mixin;
                @Mixin(Target.class)
                abstract class TargetMixin {
                  private int testmod$counter;
                  private int counter;
                  private void testmod$helper() {}
                }
                """))
                .addOutputLines("test/TargetMixin.java", Sources.lines("""
                package test;
                import org.spongepowered.asm.mixin.Mixin;
                import org.spongepowered.asm.mixin.Unique;
                @Mixin(Target.class)
                abstract class TargetMixin {
                  @Unique private int testmod$counter;
                  @Unique private int counter;
                  @Unique private void testmod$helper() {}
                }
                """))
                .doTest();
    }
}
