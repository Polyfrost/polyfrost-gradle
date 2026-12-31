package org.example.mod.mixins;

import org.example.game.Game;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;

@Mixin(Game.class)
public abstract class Mixin_Targets {
    private static final String RENDER = "Lorg/example/game/Game;render(I)V";

    @Inject(method = "tick", at = @At("HEAD"))
    private void goodHead() {
    }

    @Inject(method = {"tick()V", "olderTick"}, at = @At(value = "INVOKE", target = RENDER, ordinal = 1))
    private void goodCall() {
    }

    @Inject(method = "render*", at = @At("HEAD"))
    private void goodWildcard() {
    }

    @Inject(method = "render(Ljava/lang/String;)V", at = @At("HEAD"))
    private void goodOverload() {
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lorg/example/game/Game;gone()V"), require = 0, expect = 0)
    private void goodOptional() {
    }

    @Inject(method = "tick", at = @At(value = "FIELD", target = "Lorg/example/game/Game;ticks:I", opcode = 181))
    private void goodField() {
    }

    @Inject(method = "othermod$added", at = @At("HEAD"), require = 0)
    private void goodAddedByMixin() {
    }

    @Inject(method = "move", at = @At("HEAD"))
    private void goodDelegate() {
    }

    @Inject(method = "gone", at = @At("HEAD"), require = 0)
    private void badMethod() {
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Lorg/example/game/Game;gone()V"), require = 0)
    private void badCall() {
    }

    @Inject(method = "tick", at = @At(value = "INVOKE", target = RENDER, ordinal = 2), require = 0)
    private void badOrdinal() {
    }

    @Inject(method = "tick", at = @At(value = "FIELD", target = "Lorg/example/game/Game;limit:I", opcode = 181), require = 0)
    private void badOpcode() {
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void badOverload() {
    }
}
