package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class VanillaAccessorTest {
    private final CompilationTestHelper helper = Sources.helper(VanillaAccessor.class, getClass());

    @Test
    void flagsAccessorsAndInvokersOnMinecraftClasses() {
        helper.addSourceLines("test/MinecraftAccessor.java", Sources.mixin("""
                import net.minecraft.client.Minecraft;
                @Mixin(Minecraft.class)
                interface MinecraftAccessor {
                  // BUG: Diagnostic contains: class tweaker
                  @Accessor("fps")
                  int testmod$fps();
                  // BUG: Diagnostic contains: class tweaker
                  @Invoker("tick")
                  void testmod$tick();
                }
                @Mixin(targets = "net.minecraft.client.Minecraft")
                interface NamedAccessor {
                  // BUG: Diagnostic contains: class tweaker
                  @Accessor("fps")
                  int testmod$fps();
                }
                """))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void isSuppressedByItsOwnAllowInjector() {
        helper.addSourceLines("test/MinecraftAccessor.java", Sources.mixin("""
                import net.minecraft.client.Minecraft;
                @Mixin(Minecraft.class)
                interface MinecraftAccessor {
                  @AllowInjector.VanillaAccessor(reason = "Needed for this test")
                  @Accessor("fps")
                  int testmod$fps();
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void allowsAccessorsOnOtherClasses() {
        helper.addSourceLines("test/TargetAccessor.java", Sources.mixin("""
                @Mixin(Target.class)
                interface TargetAccessor {
                  @Accessor("value")
                  int testmod$value();
                }
                @Mixin(targets = "com.example.OtherMod")
                interface OtherAccessor {
                  @Accessor("value")
                  int testmod$value();
                }
                """))
                .expectNoDiagnostics()
                .doTest();
    }
}
