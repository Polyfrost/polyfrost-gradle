package org.polyfrost.lint.mixin;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.errorprone.BugPattern;
import com.google.errorprone.bugpatterns.BugChecker;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReceiver;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Cancellable;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.polyfrost.lint.annotations.AllowInjector;
import org.spongepowered.asm.mixin.Intrinsic;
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
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Surrogate;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

class RulesTest {
    private static final List<Class<? extends BugChecker>> CHECKS = List.of(
            NoRedirect.class,
            NoOverwrite.class,
            NoModifyConstant.class,
            CancellableInject.class,
            ModifyArgs.class,
            MixinMemberPrefix.class,
            OriginalCall.class,
            NamedLocalOnObfuscated.class,
            MixinOverride.class,
            VanillaAccessor.class,
            DuckInterface.class,
            MixinClassModifiers.class,
            OwnCodeMixin.class,
            BrittleInjectionPoint.class,
            InlineWrap.class,
            LocalArgument.class,
            AllowInjectorReason.class,
            PreferKotlin.class,
            KotlinObjectAccess.class);

    private static final Pattern OBJECT = Pattern.compile("\\{([^{}]*)}");
    private static final Pattern FIELD = Pattern.compile("\"(\\w+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    @Test
    void rulesJsonDescribesEveryCheck() throws IOException {
        String json;
        try (InputStream stream = MixinNames.class.getResourceAsStream("rules.json")) {
            assertNotNull(stream);
            json = new String(stream.readAllBytes(), UTF_8);
        }
        Map<String, Map<String, String>> rules = new LinkedHashMap<>();
        Matcher object = OBJECT.matcher(json);
        while (object.find()) {
            Map<String, String> fields = new LinkedHashMap<>();
            Matcher field = FIELD.matcher(object.group(1));
            while (field.find()) {
                fields.put(field.group(1), field.group(2));
            }
            rules.put(fields.get("id"), fields);
        }
        assertEquals(
                CHECKS.stream().map(Class::getSimpleName).toList(),
                List.copyOf(rules.keySet()));
        for (Class<? extends BugChecker> check : CHECKS) {
            Map<String, String> rule = rules.get(check.getSimpleName());
            assertEquals(Set.of("id", "severity", "summary", "fix"), rule.keySet());
            assertEquals(check.getAnnotation(BugPattern.class).severity().name(), rule.get("severity"));
            assertFalse(rule.get("summary").isBlank());
            assertFalse(rule.get("fix").isBlank());
        }
    }

    @Test
    void everyCheckIsRegisteredAsAPlugin() {
        Set<String> loaded = ServiceLoader.load(BugChecker.class).stream()
                .map(provider -> provider.type().getName())
                .collect(Collectors.toSet());
        Set<String> expected = CHECKS.stream().map(Class::getName).collect(Collectors.toSet());
        // has no rule of its own because it reports as UnusedVariable
        expected.add(MixinUnusedVariable.class.getName());
        assertEquals(expected, loaded);
        ServiceLoader.load(BugChecker.class).forEach(checker -> assertNotNull(checker.canonicalName()));
    }

    @Test
    @SuppressWarnings("deprecation") // MixinNames still has to match the deprecated v1 WrapWithCondition
    void namesMatchTheMixinClasspath() {
        Map<String, Class<?>> expected = new LinkedHashMap<>();
        expected.put(MixinNames.MIXIN, Mixin.class);
        expected.put(MixinNames.SHADOW, Shadow.class);
        expected.put(MixinNames.UNIQUE, Unique.class);
        expected.put(MixinNames.OVERWRITE, Overwrite.class);
        expected.put(MixinNames.INTRINSIC, Intrinsic.class);
        expected.put(MixinNames.ACCESSOR, Accessor.class);
        expected.put(MixinNames.INVOKER, Invoker.class);
        expected.put(MixinNames.INJECT, Inject.class);
        expected.put(MixinNames.REDIRECT, Redirect.class);
        expected.put(MixinNames.MODIFY_ARG, ModifyArg.class);
        expected.put(MixinNames.MODIFY_ARGS, org.spongepowered.asm.mixin.injection.ModifyArgs.class);
        expected.put(MixinNames.MODIFY_CONSTANT, ModifyConstant.class);
        expected.put(MixinNames.MODIFY_VARIABLE, ModifyVariable.class);
        expected.put(MixinNames.SURROGATE, Surrogate.class);
        expected.put(MixinNames.AT, At.class);
        expected.put(MixinNames.CONSTANT, Constant.class);
        expected.put(MixinNames.CALLBACK_INFO, CallbackInfo.class);
        expected.put(MixinNames.CALLBACK_INFO_RETURNABLE, CallbackInfoReturnable.class);
        expected.put(MixinNames.WRAP_OPERATION, WrapOperation.class);
        expected.put(MixinNames.OPERATION, Operation.class);
        expected.put(MixinNames.WRAP_METHOD, WrapMethod.class);
        expected.put(MixinNames.MODIFY_EXPRESSION_VALUE, ModifyExpressionValue.class);
        expected.put(MixinNames.MODIFY_RECEIVER, ModifyReceiver.class);
        expected.put(MixinNames.MODIFY_RETURN_VALUE, ModifyReturnValue.class);
        expected.put(MixinNames.WRAP_WITH_CONDITION, com.llamalad7.mixinextras.injector.WrapWithCondition.class);
        expected.put(MixinNames.WRAP_WITH_CONDITION_V2, com.llamalad7.mixinextras.injector.v2.WrapWithCondition.class);
        expected.put(MixinNames.LOCAL, Local.class);
        expected.put(MixinNames.SHARE, Share.class);
        expected.put(MixinNames.CANCELLABLE, Cancellable.class);
        expected.put(MixinNames.ALLOW_INJECTOR, AllowInjector.class);
        expected.forEach((name, type) -> assertEquals(type.getName(), name));
        assertEquals(ModifyExpressionValue.class.getPackageName(), MixinNames.MIXINEXTRAS_INJECTOR_PACKAGE);
    }
}
