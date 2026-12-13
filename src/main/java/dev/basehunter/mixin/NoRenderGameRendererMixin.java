package dev.basehunter.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.basehunter.modules.render.NoRender;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class NoRenderGameRendererMixin {
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void basehunter$noHurtCam(CameraRenderState state, PoseStack pose, CallbackInfo ci) {
        if (NoRender.INSTANCE != null && NoRender.hide(NoRender.INSTANCE.hurtCam)) ci.cancel();
    }

    @Inject(method = "displayItemActivation", at = @At("HEAD"), cancellable = true)
    private void basehunter$noTotem(ItemStack stack, CallbackInfo ci) {
        if (NoRender.INSTANCE != null && NoRender.hide(NoRender.INSTANCE.totem)) ci.cancel();
    }
}
