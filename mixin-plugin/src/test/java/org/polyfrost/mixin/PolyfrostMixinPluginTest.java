package org.polyfrost.mixin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

class PolyfrostMixinPluginTest {
    private static final String INSTALLED = PolyfrostMixinPluginTest.class.getName();
    private static final String MISSING = "com.example.othermod.Hud$Element";

    private final PolyfrostMixinPlugin plugin = new PolyfrostMixinPlugin();

    @Pseudo
    @Mixin(targets = MISSING)
    static class Optional {
    }

    @Mixin(targets = MISSING)
    static class Required {
    }

    @Test
    void leavesOutOptionalMixinsWhoseTargetIsMissing() {
        assertFalse(plugin.shouldApplyMixin(MISSING, Optional.class.getName()));
    }

    @Test
    void keepsOptionalMixinsWhoseTargetExists() {
        assertTrue(plugin.shouldApplyMixin(INSTALLED, Optional.class.getName()));
    }

    @Test
    void keepsRequiredMixinsWhoseTargetIsMissingSoMixinReportsThem() {
        assertTrue(plugin.shouldApplyMixin(MISSING, Required.class.getName()));
    }
}
