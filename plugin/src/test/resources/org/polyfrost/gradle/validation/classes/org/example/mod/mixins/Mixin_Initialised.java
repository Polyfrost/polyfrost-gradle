package org.example.mod.mixins;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.client.Minecraft")
public abstract class Mixin_Initialised {
    @Deprecated
    private final Object first = new Object();
    @Deprecated
    private long second = System.nanoTime();
    @Deprecated
    private final boolean last = check(getClass());

    private static boolean check(Class<?> type) {
        return type != null;
    }
}
