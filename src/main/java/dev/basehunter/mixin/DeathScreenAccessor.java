package dev.basehunter.mixin;

import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(DeathScreen.class)
public interface DeathScreenAccessor {
    @Accessor("causeOfDeath") Component basehunter$cause();
    @Accessor("hardcore") boolean basehunter$hardcore();
    @Invoker("handleExitToTitleScreen") void basehunter$exitToTitle();
}
