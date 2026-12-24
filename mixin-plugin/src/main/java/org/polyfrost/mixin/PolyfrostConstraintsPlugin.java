package org.polyfrost.mixin;

import com.moulberry.mixinconstraints.ConstraintsMixinPlugin;

/**
 * A {@link PolyfrostMixinPlugin} that also follows MixinConstraints' annotations, such as {@code @IfModLoaded}.
 * polyfrost-gradle uses it instead when the mod calls {@code mixinConstraints()}, which bundles MixinConstraints.
 */
public class PolyfrostConstraintsPlugin extends PolyfrostMixinPlugin {
    private final ConstraintsMixinPlugin constraints = new ConstraintsMixinPlugin();

    @Override
    public void onLoad(String mixinPackage) {
        super.onLoad(mixinPackage);
        constraints.onLoad(mixinPackage);
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return constraints.shouldApplyMixin(targetClassName, mixinClassName) && super.shouldApplyMixin(targetClassName, mixinClassName);
    }
}
