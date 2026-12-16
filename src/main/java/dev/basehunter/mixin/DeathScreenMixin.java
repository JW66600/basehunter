package dev.basehunter.mixin;

import dev.basehunter.modules.render.DeathScreens;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Custom death screens: our module draws instead of vanilla when it's on. */
@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin extends Screen {
    protected DeathScreenMixin(Component title) { super(title); }

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void basehunter$bg(GuiGraphicsExtractor g, int mx, int my, float d, CallbackInfo ci) {
        if (DeathScreens.background((DeathScreen) (Object) this, g, width, height)) ci.cancel();
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void basehunter$render(GuiGraphicsExtractor g, int mx, int my, float d, CallbackInfo ci) {
        if (DeathScreens.render((DeathScreen) (Object) this, g, width, height, mx, my)) ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void basehunter$click(MouseButtonEvent e, boolean dbl, CallbackInfoReturnable<Boolean> cir) {
        if (DeathScreens.click((DeathScreen) (Object) this, e.x(), e.y())) cir.setReturnValue(true);
    }
}
