package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class MixinOverrideTest {
    private final CompilationTestHelper helper = Sources.helper(MixinOverride.class, getClass());

    @Test
    void flagsOverrideOfSuperclassMethodAsWarning() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin extends Parent {
                  // BUG: Diagnostic contains: instanceof
                  @Override
                  public void render() {}
                }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void flagsOverrideWithoutAnnotation() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin extends Parent {
                  // BUG: Diagnostic contains: Parent.size()
                  protected int size() { return 2; }
                }
                """))
                .doTest();
    }

    @Test
    void allowsInterfaceImplementationsShadowsAndPlainClasses() {
        helper.addSourceLines("test/TargetMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                abstract class TargetMixin extends Parent implements Runnable, Duck {
                  @Shadow
                  public abstract void render();
                  @Override
                  public void run() {}
                  @Override
                  public int testmod$size() { return 3; }
                  @Unique
                  private void testmod$helper() {}
                }
                """))
                .addSourceLines("test/Plain.java", Sources.lines("""
                package test;
                class Plain extends Parent {
                  @Override
                  public void render() {}
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
