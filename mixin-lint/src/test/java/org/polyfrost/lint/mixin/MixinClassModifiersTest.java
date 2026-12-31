package org.polyfrost.lint.mixin;

import com.google.errorprone.BugCheckerRefactoringTestHelper;
import com.google.errorprone.CompilationTestHelper;
import org.junit.jupiter.api.Test;

class MixinClassModifiersTest {
    private final CompilationTestHelper helper = Sources.helper(MixinClassModifiers.class, getClass());

    @Test
    void flagsMixinClassesThatAreNotPackagePrivateAndAbstract() {
        helper.addSourceLines("test/PublicMixin.java", Sources.mixin("""
                @Mixin(Target.class)
                // BUG: Diagnostic contains: `abstract class PublicMixin`
                public abstract class PublicMixin {
                  @Mixin(Parent.class)
                  // BUG: Diagnostic contains: `abstract static class NestedMixin`
                  protected static class NestedMixin {}
                }
                @Mixin(Target.class)
                // BUG: Diagnostic contains: `abstract class ConcreteMixin`
                class ConcreteMixin {}
                @Mixin(Target.class)
                // BUG: Diagnostic contains: `abstract class FinalMixin`
                final class FinalMixin {}
                """))
                .doTest();
    }

    @Test
    void allowsPackagePrivateAbstractMixinsInterfacesAndOtherClasses() {
        helper.addSourceLines("test/TargetAccessor.java", Sources.mixin("""
                @Mixin(Target.class)
                public interface TargetAccessor {
                  @Accessor("value") int testmod$value();
                }
                @Mixin(Target.class)
                abstract class TargetMixin {
                  static final class Helper {}
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void fixesTheModifiers() {
        BugCheckerRefactoringTestHelper.newInstance(MixinClassModifiers.class, getClass())
                .addInputLines("test/Mixins.java", """
                        package test;
                        import org.spongepowered.asm.mixin.Mixin;
                        class Mixins {
                          @Mixin(String.class)
                          public static class A {}
                          @Mixin(String.class)
                          public abstract static class B {}
                          @Mixin(String.class)
                          static final class C {}
                          @Mixin(String.class) public static final class D {}
                          @Mixin(String.class)
                          static class E {}
                        }
                        """)
                .addOutputLines("test/Mixins.java", """
                        package test;
                        import org.spongepowered.asm.mixin.Mixin;
                        class Mixins {
                          @Mixin(String.class)
                          abstract static class A {}
                          @Mixin(String.class)
                          abstract static class B {}
                          @Mixin(String.class)
                          abstract static class C {}
                          @Mixin(String.class) abstract static class D {}
                          @Mixin(String.class)
                          abstract static class E {}
                        }
                        """)
                .doTest();
    }
}
