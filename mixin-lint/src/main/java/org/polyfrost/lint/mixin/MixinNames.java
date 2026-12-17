package org.polyfrost.lint.mixin;

import java.util.Set;
import org.polyfrost.lint.annotations.AllowInjector;

public final class MixinNames {
    public static final String MIXIN = "org.spongepowered.asm.mixin.Mixin";
    public static final String SHADOW = "org.spongepowered.asm.mixin.Shadow";
    public static final String UNIQUE = "org.spongepowered.asm.mixin.Unique";
    public static final String OVERWRITE = "org.spongepowered.asm.mixin.Overwrite";
    public static final String INTRINSIC = "org.spongepowered.asm.mixin.Intrinsic";
    public static final String ACCESSOR = "org.spongepowered.asm.mixin.gen.Accessor";
    public static final String INVOKER = "org.spongepowered.asm.mixin.gen.Invoker";

    public static final String INJECT = "org.spongepowered.asm.mixin.injection.Inject";
    public static final String REDIRECT = "org.spongepowered.asm.mixin.injection.Redirect";
    public static final String MODIFY_ARG = "org.spongepowered.asm.mixin.injection.ModifyArg";
    public static final String MODIFY_ARGS = "org.spongepowered.asm.mixin.injection.ModifyArgs";
    public static final String MODIFY_CONSTANT = "org.spongepowered.asm.mixin.injection.ModifyConstant";
    public static final String MODIFY_VARIABLE = "org.spongepowered.asm.mixin.injection.ModifyVariable";
    public static final String SURROGATE = "org.spongepowered.asm.mixin.injection.Surrogate";
    public static final String AT = "org.spongepowered.asm.mixin.injection.At";
    public static final String CONSTANT = "org.spongepowered.asm.mixin.injection.Constant";
    public static final String CALLBACK_INFO = "org.spongepowered.asm.mixin.injection.callback.CallbackInfo";
    public static final String CALLBACK_INFO_RETURNABLE =
            "org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable";

    public static final String WRAP_OPERATION = "com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation";
    public static final String OPERATION = "com.llamalad7.mixinextras.injector.wrapoperation.Operation";
    public static final String WRAP_METHOD = "com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod";
    public static final String MODIFY_EXPRESSION_VALUE = "com.llamalad7.mixinextras.injector.ModifyExpressionValue";
    public static final String MODIFY_RECEIVER = "com.llamalad7.mixinextras.injector.ModifyReceiver";
    public static final String MODIFY_RETURN_VALUE = "com.llamalad7.mixinextras.injector.ModifyReturnValue";
    public static final String WRAP_WITH_CONDITION = "com.llamalad7.mixinextras.injector.WrapWithCondition";
    public static final String WRAP_WITH_CONDITION_V2 = "com.llamalad7.mixinextras.injector.v2.WrapWithCondition";
    public static final String LOCAL = "com.llamalad7.mixinextras.sugar.Local";
    public static final String SHARE = "com.llamalad7.mixinextras.sugar.Share";
    public static final String CANCELLABLE = "com.llamalad7.mixinextras.sugar.Cancellable";
    public static final String LOCAL_REF_PACKAGE = "com.llamalad7.mixinextras.sugar.ref";
    public static final String MIXINEXTRAS_INJECTOR_PACKAGE = "com.llamalad7.mixinextras.injector";

    public static final String ALLOW_INJECTOR = AllowInjector.class.getName();

    public static final Set<String> INJECTORS = Set.of(
            INJECT,
            REDIRECT,
            MODIFY_ARG,
            MODIFY_ARGS,
            MODIFY_CONSTANT,
            MODIFY_VARIABLE,
            SURROGATE,
            WRAP_OPERATION,
            WRAP_METHOD,
            MODIFY_EXPRESSION_VALUE,
            MODIFY_RECEIVER,
            MODIFY_RETURN_VALUE,
            WRAP_WITH_CONDITION,
            WRAP_WITH_CONDITION_V2);

    public static final Set<String> SUGAR = Set.of(LOCAL, SHARE, CANCELLABLE);

    /**
     * MixinExtras injectors whose handlers can take the enclosing method's parameters after their own.
     */
    public static final Set<String> TRAILING_ARGS_INJECTORS = Set.of(
            WRAP_OPERATION,
            MODIFY_EXPRESSION_VALUE,
            MODIFY_RECEIVER,
            MODIFY_RETURN_VALUE,
            WRAP_WITH_CONDITION,
            WRAP_WITH_CONDITION_V2);

    private MixinNames() {}
}
