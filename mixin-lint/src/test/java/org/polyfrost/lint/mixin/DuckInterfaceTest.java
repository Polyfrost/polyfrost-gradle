package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class DuckInterfaceTest {
    private final CompilationTestHelper helper = Sources.helper(DuckInterface.class, getClass());

    @Test
    void flagsInterfacesAMinecraftClassDoesNotHaveYet() {
        helper.addSourceLines("test/MinecraftMixin.java", Sources.mixin("""
                import net.minecraft.client.Minecraft;
                @Mixin(Minecraft.class)
                abstract class MinecraftMixin
                    // BUG: Diagnostic contains: inject-interface net/minecraft/client/Minecraft test/Duck
                    implements Duck {
                  @Override
                  public int testmod$size() { return 1; }
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsInjectedJdkAndNonMinecraftInterfaces() {
        helper.addSourceLines("test/OptionsMixin.java", Sources.mixin("""
                import net.minecraft.client.Minecraft;
                import net.minecraft.client.Options;
                @Mixin(Options.class)
                abstract class OptionsMixin implements Duck {}
                @Mixin(Target.class)
                abstract class TargetMixin implements Duck {}
                @Mixin(Minecraft.class)
                abstract class RunnableMixin implements Runnable {}
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void isSuppressedByItsOwnAllowInjectorOnTheClass() {
        helper.addSourceLines("test/MinecraftMixin.java", Sources.mixin("""
                import net.minecraft.client.Minecraft;
                @AllowInjector.DuckInterface(reason = "Needed for this test")
                @Mixin(Minecraft.class)
                abstract class MinecraftMixin implements Duck {}
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void skipsLoadersWithoutClassTweakerInterfaceInjection() {
        helper.setArgs("-XepOpt:Polyfrost:Loader=neoforge")
                .addSourceLines("test/MinecraftMixin.java", Sources.mixin("""
                import net.minecraft.client.Minecraft;
                @Mixin(Minecraft.class)
                abstract class MinecraftMixin implements Duck {}
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
