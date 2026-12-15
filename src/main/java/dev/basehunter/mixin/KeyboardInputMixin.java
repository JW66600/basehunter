package dev.basehunter.mixin;

import dev.basehunter.modules.render.Freecam;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    /** Freecam: the player doesn't move while the camera flies. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void basehunter$freeze(CallbackInfo ci) {
        if (Freecam.on() || dev.basehunter.util.InvUtils.freezeTicks > 0) {
            boolean twerk = Freecam.on() && dev.basehunter.modules.fun.Emotes.twerkCrouch();
            this.keyPresses = twerk ? new Input(false, false, false, false, false, true, false) : Input.EMPTY;
            this.moveVector = Vec2.ZERO;
            return;
        }
        if (dev.basehunter.modules.movement.InventoryMove.active()) {
            var im = dev.basehunter.modules.movement.InventoryMove.INSTANCE;
            var o = net.minecraft.client.Minecraft.getInstance().options;
            boolean f = im.down(o.keyUp), b = im.down(o.keyDown), l = im.down(o.keyLeft), r = im.down(o.keyRight);
            this.keyPresses = new Input(f, b, l, r, im.jump.get() && im.down(o.keyJump), im.sneak.get() && im.down(o.keyShift), im.down(o.keySprint));
            this.moveVector = new Vec2((l == r ? 0 : l ? 1 : -1), (f == b ? 0 : f ? 1 : -1)).normalized();
            im.look();
        }
    }
}
