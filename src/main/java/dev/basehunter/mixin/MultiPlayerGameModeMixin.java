package dev.basehunter.mixin;

import dev.basehunter.modules.combat.AutoCrystal;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Crystal lock: cancels hits on end crystals while Auto Crystal's lock is running. */
@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void basehunter$crystalLock(Player player, Entity target, CallbackInfo ci) {
        if (target instanceof EndCrystal && !AutoCrystal.allowCrystalHit()) { ci.cancel(); return; }
        dev.basehunter.util.InputStats.attacked(target);
        dev.basehunter.modules.combat.HitEffects.onAttack(target);
    }
}
