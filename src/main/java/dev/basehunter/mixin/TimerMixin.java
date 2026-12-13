package dev.basehunter.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.basehunter.modules.movement.Timer;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DeltaTracker.Timer.class)
public abstract class TimerMixin {
    /** Shorter target time per tick = more ticks per second. */
    @ModifyExpressionValue(method = "advanceGameTime",
        at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/floats/FloatUnaryOperator;apply(F)F"))
    private float basehunter$timer(float mspt) {
        return mspt / Timer.factor();
    }
}
