package dev.basehunter.mixin;

import dev.basehunter.util.InputStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts clicks for the CPS and keystrokes HUD. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void basehunter$click(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action == 1 && Minecraft.getInstance().gui.screen() == null) InputStats.click(info.button());
        // Free cam base marking: the click is ours, the game never sees it (no hitting/placing from your real body).
        if (dev.basehunter.modules.base.BaseMarking.active() && info.button() <= 2) {
            if (action == 1) dev.basehunter.modules.base.BaseMarking.click(info.button());
            ci.cancel();
        }
    }
}
