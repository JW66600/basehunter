package dev.basehunter.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MultiPlayerGameMode.class)
public interface MultiPlayerGameModeAccessor {
    @Accessor("destroyDelay")
    void basehunter$setDestroyDelay(int delay);

    @Accessor("destroyProgress")
    float basehunter$getDestroyProgress();

    @Accessor("destroyProgress")
    void basehunter$setDestroyProgress(float progress);

    @Accessor("destroyBlockPos")
    net.minecraft.core.BlockPos basehunter$getDestroyBlockPos();
}
