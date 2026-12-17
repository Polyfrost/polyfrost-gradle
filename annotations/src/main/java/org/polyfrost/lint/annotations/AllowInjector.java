package org.polyfrost.lint.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Suppressions for single mixin-lint checks.
 *
 * <p>Each annotation turns off only the check it is named after, on the element it marks. Its reason
 * says why the safer option does not work there, in at most 100 characters.
 */
public final class AllowInjector {
    private AllowInjector() {}

    /**
     * Allows a {@code @Redirect} ({@code NoRedirect}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface Redirect {
        String reason();
    }

    /**
     * Allows an {@code @Overwrite} ({@code NoOverwrite}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface Overwrite {
        String reason();
    }

    /**
     * Allows a {@code @ModifyConstant} ({@code NoModifyConstant}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface ModifyConstant {
        String reason();
    }

    /**
     * Allows a cancellable {@code @Inject} or {@code @Cancellable} ({@code CancellableInject}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface CancellableInject {
        String reason();
    }

    /**
     * Allows a {@code @ModifyArgs} ({@code ModifyArgs}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface ModifyArgs {
        String reason();
    }

    /**
     * Allows a mixin member without {@code @Unique} or the mod ID prefix ({@code MixinMemberPrefix}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target({ElementType.METHOD, ElementType.FIELD})
    public @interface MixinMemberPrefix {
        String reason();
    }

    /**
     * Allows a wrap handler that calls {@code original.call(...)} never, or more than once on a path
     * ({@code OriginalCall}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface OriginalCall {
        String reason();
    }

    /**
     * Allows a named local on an obfuscated Minecraft version ({@code NamedLocalOnObfuscated}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface NamedLocalOnObfuscated {
        String reason();
    }

    /**
     * Allows a mixin method that overrides a superclass method ({@code MixinOverride}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface MixinOverride {
        String reason();
    }

    /**
     * Allows an {@code @Accessor} or {@code @Invoker} on a Minecraft class ({@code VanillaAccessor}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface VanillaAccessor {
        String reason();
    }

    /**
     * Allows a mixin to add an interface to a Minecraft class without class tweaker interface injection
     * ({@code DuckInterface}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.TYPE)
    public @interface DuckInterface {
        String reason();
    }

    /**
     * Allows {@code @Local} for a parameter of the enclosing method ({@code LocalArgument}).
     */
    @Retention(RetentionPolicy.SOURCE)
    @Target(ElementType.METHOD)
    public @interface LocalArgument {
        String reason();
    }
}
