package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import org.junit.jupiter.api.Test;

class BrittleInjectionPointTest {
    private static final String TARGET = "target = \"Ltest/Target;compute(I)I\"";

    private final CompilationTestHelper helper = Sources.helper(BrittleInjectionPoint.class, getClass());

    private static String[] mixin(String members) {
        return Sources.mixin("import org.spongepowered.asm.mixin.injection.callback.LocalCapture;\n"
                + "@Mixin(Target.class)\nabstract class TargetMixin {\n" + members.replace("TARGET", TARGET) + "}\n");
    }

    @Test
    void flagsPointsThatDependOnTheInstructionsAroundTheTarget() {
        helper.addSourceLines("test/TargetMixin.java", mixin("""
                  // BUG: Diagnostic contains: INVOKE_ASSIGN
                  @Inject(method = "twice", at = @At(value = "INVOKE_ASSIGN", TARGET))
                  private void testmod$assign(CallbackInfo ci) {}
                  // BUG: Diagnostic contains: one instruction too early
                  @Inject(method = "twice", at = @At(value = "INVOKE", TARGET, shift = At.Shift.BEFORE))
                  private void testmod$before(CallbackInfo ci) {}
                  // BUG: Diagnostic contains: counts instructions
                  @Inject(method = "twice", at = {@At("HEAD"), @At(value = "INVOKE", TARGET, shift = At.Shift.BY, by = 2)})
                  private void testmod$by(CallbackInfo ci) {}
                  // BUG: Diagnostic contains: reads and writes
                  @Inject(method = "twice", at = @At(value = "FIELD", target = "Ltest/Target;count:I"))
                  private void testmod$field(CallbackInfo ci) {}
                  // BUG: Diagnostic contains: @Local
                  @Inject(method = "twice", at = @At("TAIL"), locals = LocalCapture.CAPTURE_FAILHARD)
                  private void testmod$locals(CallbackInfo ci, int x) {}
                """))
                .doTest();
    }

    @Test
    void allowsStablePoints() {
        helper.addSourceLines("test/TargetMixin.java", mixin("""
                  @Inject(method = "twice", at = @At(value = "INVOKE", TARGET, shift = At.Shift.AFTER))
                  private void testmod$after(CallbackInfo ci) {}
                  @Inject(method = "twice", at = @At(value = "INVOKE", TARGET, shift = At.Shift.NONE))
                  private void testmod$none(CallbackInfo ci) {}
                  @Inject(method = "twice", at = @At(value = "FIELD", target = "Ltest/Target;count:I", opcode = 180))
                  private void testmod$read(CallbackInfo ci) {}
                  @Inject(method = "twice", at = @At("HEAD"), locals = LocalCapture.NO_CAPTURE)
                  private void testmod$noCapture(CallbackInfo ci) {}
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
