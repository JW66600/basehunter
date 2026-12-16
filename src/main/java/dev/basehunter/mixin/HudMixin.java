package dev.basehunter.mixin;

import dev.basehunter.modules.render.KillEffect;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the crosshair, hotbar and status effects while a Kill Effect cinematic plays. */
@Mixin(Hud.class)
public abstract class HudMixin {
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void basehunter$crosshair(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (KillEffect.hideVanillaHud() || dev.basehunter.modules.render.DeathScreens.hideHud() || dev.basehunter.modules.render.Crosshair.replacesVanilla()) ci.cancel();
    }

    @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true)
    private void basehunter$hotbar(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (KillEffect.hideVanillaHud() || dev.basehunter.modules.render.DeathScreens.hideHud()) ci.cancel();
    }

    @Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
    private void basehunter$effects(GuiGraphicsExtractor g, DeltaTracker d, CallbackInfo ci) {
        if (KillEffect.hideVanillaHud() || dev.basehunter.modules.render.DeathScreens.hideHud()) ci.cancel();
    }
}
