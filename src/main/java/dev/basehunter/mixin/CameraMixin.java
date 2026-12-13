package dev.basehunter.mixin;

import dev.basehunter.modules.render.Freecam;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow private boolean detached;

    @Shadow protected abstract void setRotation(float yRot, float xRot);
    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void basehunter$freecam(float partialTicks, CallbackInfo ci) {
        if (!Freecam.on()) {
            Camera self = (Camera) (Object) this;
            double[] k = dev.basehunter.modules.render.KillEffect.cameraPose(self.position(), self.yRot(), self.xRot(), partialTicks);
            if (k != null) {
                setRotation((float) k[3], (float) k[4]);
                setPosition(new Vec3(k[0], k[1], k[2]));
                detached = true;
            }
            return;
        }
        Freecam f = Freecam.INSTANCE;
        setRotation(f.yaw, f.pitch);
        setPosition(f.lerpPos(partialTicks));
        detached = true;
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void basehunter$zoom(float partialTicks, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(dev.basehunter.modules.render.Zoom.apply(cir.getReturnValue()));
    }
}
