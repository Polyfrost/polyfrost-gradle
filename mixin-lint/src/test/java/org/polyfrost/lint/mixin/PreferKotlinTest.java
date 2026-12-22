package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.sun.tools.javac.main.Main.Result;
import org.junit.jupiter.api.Test;

class PreferKotlinTest {
    private final CompilationTestHelper helper = CompilationTestHelper.newInstance(PreferKotlin.class, getClass());

    @Test
    void flagsEachTopLevelClassOnce() {
        helper.addSourceLines("test/Util.java", """
                package test;
                // BUG: Diagnostic contains: Write Util in Kotlin
                public final class Util {
                  static class Nested {}
                }
                """.split("\n"))
                .addSourceLines("test/Listener.java", """
                package test;
                // BUG: Diagnostic contains: Write Listener in Kotlin
                interface Listener {}
                """.split("\n"))
                .expectResult(Result.ERROR)
                .doTest();
    }

    @Test
    void allowsMixinsAndWhatMixinLoads() {
        helper.addSourceLines("test/TargetMixin.java", """
                package test;
                import org.spongepowered.asm.mixin.Mixin;
                @Mixin(String.class)
                abstract class TargetMixin {
                  private static class Holder {}
                }
                """.split("\n"))
                .addSourceLines("test/BasePlugin.java", """
                package test;
                import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
                abstract class BasePlugin implements IMixinConfigPlugin {}
                """.split("\n"))
                .addSourceLines("test/Plugin.java", """
                package test;
                abstract class Plugin extends BasePlugin {}
                """.split("\n"))
                .expectNoDiagnostics()
                .doTest();
    }

    @Test
    void allowsGeneratedSuppressedAndListedClasses() {
        helper.setArgs("-XepOpt:Polyfrost:JavaPackages=net.minecraftforge,test.api")
                .addSourceLines("test/Made.java", """
                package test;
                @javax.annotation.processing.Generated("tool")
                class Made {}
                """.split("\n"))
                .addSourceLines("test/Suppressed.java", """
                package test;
                @SuppressWarnings("PreferKotlin")
                class Suppressed {}
                """.split("\n"))
                .addSourceLines("test/api/Api.java", """
                package test.api;
                public class Api {}
                """.split("\n"))
                .addSourceLines("test/api/sub/Sub.java", """
                package test.api.sub;
                public class Sub {}
                """.split("\n"))
                .addSourceLines("test/apis/Other.java", """
                package test.apis;
                // BUG: Diagnostic contains: Write Other in Kotlin
                public class Other {}
                """.split("\n"))
                .doTest();
    }
}
