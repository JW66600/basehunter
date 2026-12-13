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
        }
    }
}
