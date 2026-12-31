package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class OriginalCallTest {
    private static final String WRAP =
            "  @WrapOperation(method = \"twice\", at = @At(value = \"INVOKE\", target = \"Ltest/Target;compute(I)I\"))\n";

    private final CompilationTestHelper helper = Sources.helper(OriginalCall.class, getClass());

    private static String[] mixin(String members) {
        return Sources.mixin("@Mixin(Target.class)\nabstract class TargetMixin {\n" + members + "}\n");
    }

    @Test
    void allowsOneCallOnEveryPath() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$once(Target self, int x, Operation<Integer> original) {
                    return original.call(self, x);
                  }
                """ + WRAP + """
                  private int testmod$early(Target self, int x, Operation<Integer> original) {
                    if (x > 3) return 1;
                    return original.call(self, x);
                  }
                """ + WRAP + """
                  private int testmod$branches(Target self, int x, Operation<Integer> original) {
                    int result;
                    if (x > 3) {
                      result = original.call(self, x + 1);
                    } else {
                      result = original.call(self, x - 1);
                    }
                    return result;
                  }
                """ + WRAP + """
                  private int testmod$ternary(Target self, int x, Operation<Integer> original) {
                    return x > 0 ? original.call(self, x) : 0;
                  }
                """ + WRAP + """
                  private int testmod$shortCircuit(Target self, int x, Operation<Integer> original) {
                    boolean big = x > 0 && original.call(self, x) > 10;
                    return big ? 1 : 0;
                  }
                """ + WRAP + """
                  private int testmod$switches(Target self, int x, Operation<Integer> original) {
                    switch (x) {
                      case 1:
                        return original.call(self, 1);
                      case 2:
                        x = 5;
                        break;
                      default:
                        return original.call(self, x);
                    }
                    return original.call(self, x);
                  }
                """ + WRAP + """
                  private int testmod$arrows(Target self, int x, Operation<Integer> original) {
                    return switch (x) {
                      case 1 -> original.call(self, 1);
                      default -> {
                        int y = x * 2;
                        yield original.call(self, y);
                      }
                    };
                  }
                """ + WRAP + """
                  private int testmod$tryCatch(Target self, int x, Operation<Integer> original) {
                    try {
                      return original.call(self, x);
                    } catch (RuntimeException e) {
                      return 0;
                    } finally {
                      x = 0;
                    }
                  }
                """ + WRAP + """
                  private int testmod$spin(Target self, int x, Operation<Integer> original) {
                    while (true) {
                      if (x > 0) return original.call(self, x);
                      x++;
                    }
                  }
                """ + """
                  @WrapMethod(method = "compute")
                  private int testmod$wrapMethod(int x, Operation<Integer> original) {
                    return original.call(x) * 2;
                  }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void flagsHandlersThatNeverCallOriginal() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  // BUG: Diagnostic contains: never calls original.call
                  private int testmod$never(Target self, int x, Operation<Integer> original) {
                    return 0;
                  }
                  @WrapMethod(method = "compute")
                  // BUG: Diagnostic contains: cancellable = true
                  private int testmod$neverMethod(int x, Operation<Integer> original) {
                    return x;
                  }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void flagsMethodWrapsThatCanReturnWithoutOriginal() {
        helper.addSourceLines("test/TargetMixin.java", mixin("""
                  @WrapMethod(method = "compute")
                  // BUG: Diagnostic contains: cancellable = true
                  private int testmod$early(int x, Operation<Integer> original) {
                    if (x > 0) return 0;
                    return original.call(x);
                  }
                  @WrapMethod(method = "run")
                  // BUG: Diagnostic contains: cancellable = true
                  private void testmod$fallsOffTheEnd(Operation<Void> original) {
                    if (hashCode() > 0) original.call();
                  }
                  @WrapMethod(method = "compute")
                  // BUG: Diagnostic contains: cancellable = true
                  private int testmod$ternary(int x, Operation<Integer> original) {
                    return x > 0 ? 0 : original.call(x);
                  }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsMethodWrapsThatCatchWhatOriginalThrows() {
        helper.addSourceLines("test/TargetMixin.java", mixin("""
                  @WrapMethod(method = "compute")
                  private int testmod$returnsInTry(int x, Operation<Integer> original) {
                    try {
                      return original.call(x);
                    } catch (RuntimeException e) {
                      return 0;
                    }
                  }
                  @WrapMethod(method = "run")
                  private void testmod$fallsThrough(Operation<Void> original) {
                    try {
                      original.call();
                    } catch (RuntimeException e) {
                      hashCode();
                    }
                  }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void flagsMethodWrapsThatSkipInACatchWithoutOriginalInTheTry() {
        helper.addSourceLines("test/TargetMixin.java", mixin("""
                  @WrapMethod(method = "compute")
                  // BUG: Diagnostic contains: cancellable = true
                  private int testmod$prepareFails(int x, Operation<Integer> original) {
                    try {
                      hashCode();
                    } catch (RuntimeException e) {
                      return 0;
                    }
                    return original.call(x);
                  }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsOperationWrapsThatSkipAndMethodWrapsThatThrow() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$skipsOneCall(Target self, int x, Operation<Integer> original) {
                    return x > 0 ? 0 : original.call(self, x);
                  }
                  @WrapMethod(method = "compute")
                  private int testmod$throwsEarly(int x, Operation<Integer> original) {
                    if (x > 0) throw new IllegalStateException();
                    return x < 0 ? original.call(-x) : original.call(x);
                  }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void flagsMoreThanOneCallOnAPath() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$sequential(Target self, int x, Operation<Integer> original) {
                    int a = original.call(self, x);
                    // BUG: Diagnostic contains: more than once
                    return a + original.call(self, x);
                  }
                """ + WRAP + """
                  private int testmod$sameExpression(Target self, int x, Operation<Integer> original) {
                    // BUG: Diagnostic contains: more than once
                    return original.call(self, x) + original.call(self, 1);
                  }
                """ + WRAP + """
                  private int testmod$conditionalSecond(Target self, int x, Operation<Integer> original) {
                    int a = original.call(self, x);
                    if (a > 2) {
                      // BUG: Diagnostic contains: more than once
                      a = original.call(self, a);
                    }
                    return a;
                  }
                """ + WRAP + """
                  private int testmod$finallyCall(Target self, int x, Operation<Integer> original) {
                    try {
                      return original.call(self, x);
                    } finally {
                      // BUG: Diagnostic contains: more than once
                      original.call(self, 0);
                    }
                  }
                """ + WRAP + """
                  private int testmod$fallthrough(Target self, int x, Operation<Integer> original) {
                    switch (x) {
                      case 1:
                        original.call(self, 1);
                      case 2:
                        // BUG: Diagnostic contains: more than once
                        original.call(self, 2);
                        break;
                      default:
                        break;
                    }
                    return 0;
                  }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void callInsideALoopIsAWarning() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$loop(Target self, int x, Operation<Integer> original) {
                    int sum = 0;
                    for (int i = 0; i < x; i++) {
                      // BUG: Diagnostic contains: inside a loop
                      sum += original.call(self, i);
                    }
                    return sum;
                  }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void skipsHandlersThatPassOriginalOn() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$delegate(Target self, int x, Operation<Integer> original) {
                    return testmod$helper(original, self, x);
                  }
                """ + WRAP + """
                  private int testmod$lambda(Target self, int x, Operation<Integer> original) {
                    Supplier<Integer> later = () -> original.call(self, x);
                    return later.get();
                  }
                  @Unique
                  private static int testmod$helper(Operation<Integer> op, Target self, int x) {
                    return op.call(self, x);
                  }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void configuredWarningDowngradesTheError() {
        helper.setArgs("-Xep:OriginalCall:WARN")
                .addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  // BUG: Diagnostic contains: never calls original.call
                  private int testmod$never(Target self, int x, Operation<Integer> original) {
                    return 0;
                  }
                """))
                .expectResult(Result.OK)
                .doTest();
    }

    @Test
    void flagsArgumentsTheOperationCannotTake() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$missing(Target self, int x, Operation<Integer> original) {
                    // BUG: Diagnostic contains: takes 2 arguments (Target, int), but this passes 1
                    return original.call(x);
                  }
                """ + WRAP + """
                  private float testmod$widened(Target self, float x, Operation<Float> original, @Local int y) {
                    // BUG: Diagnostic contains: passes int where the wrapped code takes float
                    return original.call(self, y);
                  }
                """ + WRAP + """
                  private int testmod$swapped(Target self, String name, Operation<Integer> original) {
                    // BUG: Diagnostic contains: passes String where the wrapped code takes Target
                    return original.call(name, self);
                  }
                  @WrapMethod(method = "compute")
                  private int testmod$method(int x, Operation<Integer> original) {
                    // BUG: Diagnostic contains: takes 1 argument (int), but this passes 0
                    return original.call();
                  }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsArgumentsTheOperationCanTake() {
        helper.addSourceLines("test/TargetMixin.java", mixin(WRAP + """
                  private int testmod$boxed(Target self, int x, Operation<Integer> original, @Local Integer boxed) {
                    return original.call(self, boxed);
                  }
                """ + WRAP + """
                  private int testmod$object(Target self, int x, Operation<Integer> original) {
                    return original.call((Object) this, 3);
                  }
                """ + WRAP + """
                  private int testmod$nothing(Target self, String name, Operation<Integer> original) {
                    return original.call(self, null);
                  }
                """ + WRAP + """
                  private int testmod$array(Target self, int x, Operation<Integer> original) {
                    return original.call(new Object[] {self, x});
                  }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
