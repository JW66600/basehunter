package dev.basehunter.mixin;

import dev.basehunter.modules.movement.NoSlow;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "isSlowDueToUsingItem", at = @At("HEAD"), cancellable = true)
    private void basehunter$noSlow(CallbackInfoReturnable<Boolean> cir) {
        if (NoSlow.items()) cir.setReturnValue(false);
    }

    @Inject(method = "itemUseSpeedMultiplier", at = @At("HEAD"), cancellable = true)
    private void basehunter$noSlowSpeed(CallbackInfoReturnable<Float> cir) {
        if (NoSlow.items()) cir.setReturnValue(1f);
    }
}
