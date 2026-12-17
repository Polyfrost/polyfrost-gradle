package org.polyfrost.lint.mixin;

import com.google.errorprone.CompilationTestHelper;
import com.google.errorprone.bugpatterns.BugChecker;

final class Sources {
    static final String HEADER = """
            package test;
            import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
            import com.llamalad7.mixinextras.injector.ModifyReturnValue;
            import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
            import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
            import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
            import com.llamalad7.mixinextras.sugar.Cancellable;
            import com.llamalad7.mixinextras.sugar.Local;
            import java.util.function.Supplier;
            import org.polyfrost.lint.annotations.AllowInjector;
            import org.spongepowered.asm.mixin.Mixin;
            import org.spongepowered.asm.mixin.Overwrite;
            import org.spongepowered.asm.mixin.Shadow;
            import org.spongepowered.asm.mixin.Unique;
            import org.spongepowered.asm.mixin.gen.Accessor;
            import org.spongepowered.asm.mixin.gen.Invoker;
            import org.spongepowered.asm.mixin.injection.At;
            import org.spongepowered.asm.mixin.injection.Constant;
            import org.spongepowered.asm.mixin.injection.Inject;
            import org.spongepowered.asm.mixin.injection.ModifyArg;
            import org.spongepowered.asm.mixin.injection.ModifyArgs;
            import org.spongepowered.asm.mixin.injection.ModifyConstant;
            import org.spongepowered.asm.mixin.injection.ModifyVariable;
            import org.spongepowered.asm.mixin.injection.Redirect;
            import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
            import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
            import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
            """;

    static final String[] PARENT = lines("""
            package test;
            public class Parent {
              public void render() {}
              protected int size() { return 1; }
            }
            """);

    static final String[] TARGET = lines("""
            package test;
            public class Target extends Parent {
              public int value;
              public int compute(int x) { int y = x * 5; return y + 2; }
              public int twice(int x) { return compute(x) + compute(x); }
              public void run() { helper(); }
              public void helper() {}
              public void move(int dx, int dy) {}
              public void step() { move(1, 2); }
              public String name() { return "a"; }
            }
            """);

    static final String[] SIZED = lines("""
            package test;
            public interface Sized {
              int sized();
            }
            """);

    static final String[] DUCK = lines("""
            package test;
            public interface Duck {
              int testmod$size();
            }
            """);

    static final String[] MINECRAFT = lines("""
            package net.minecraft.client;
            public class Minecraft {
              private int fps;
              private void tick() {}
            }
            """);

    static final String[] OPTIONS = lines("""
            package net.minecraft.client;
            public class Options implements test.Duck {
              public int testmod$size() { return 0; }
            }
            """);

    private Sources() {}

    static String[] lines(String text) {
        return text.split("\n", -1);
    }

    static String[] mixin(String body) {
        return lines(HEADER + body);
    }

    static CompilationTestHelper helper(Class<? extends BugChecker> checker, Class<?> test) {
        return CompilationTestHelper.newInstance(checker, test)
                .addSourceLines("net/minecraft/client/Minecraft.java", MINECRAFT)
                .addSourceLines("net/minecraft/client/Options.java", OPTIONS)
                .addSourceLines("test/Parent.java", PARENT)
                .addSourceLines("test/Target.java", TARGET)
                .addSourceLines("test/Sized.java", SIZED)
                .addSourceLines("test/Duck.java", DUCK);
    }
}
