package dev.basehunter.mixin;

import dev.basehunter.modules.render.Freecam;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityMixin {
    /** Freecam: mouse look turns the camera instead of the player. */
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void basehunter$turn(double dx, double dy, CallbackInfo ci) {
        if (Freecam.on() && (Object) this == Minecraft.getInstance().player) {
            Freecam.INSTANCE.turn(dx, dy);
            ci.cancel();
        } else if (dev.basehunter.modules.render.FreeLook.on() && (Object) this == Minecraft.getInstance().player) {
            dev.basehunter.modules.render.FreeLook.INSTANCE.turn(dx, dy);
            ci.cancel();
        }
    }

    /** No Slow: cobwebs, berry bushes and powder snow don't slow you. */
    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void basehunter$noWebs(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.phys.Vec3 speed, CallbackInfo ci) {
        if ((Object) this == Minecraft.getInstance().player && dev.basehunter.modules.movement.NoSlow.webs()) ci.cancel();
    }
}
