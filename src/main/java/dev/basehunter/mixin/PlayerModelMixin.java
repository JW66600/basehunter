package dev.basehunter.mixin;

import dev.basehunter.modules.render.KillEffect;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Custom limb animation for the Kill Effect copies and for your own emotes. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void basehunter$killPose(AvatarRenderState state, CallbackInfo ci) {
        if (state.id <= dev.basehunter.util.FakeEntities.ID_START)
            KillEffect.applyPose(state.id, state.ageInTicks, (HumanoidModel<?>) (Object) this);
        else dev.basehunter.modules.fun.Emotes.animate((PlayerModel) (Object) this, state);
    }
}
