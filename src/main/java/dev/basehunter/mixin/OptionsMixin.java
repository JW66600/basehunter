package dev.basehunter.mixin;

import dev.basehunter.modules.fun.EmoteSync;
import net.minecraft.client.Options;
import net.minecraft.server.level.ClientInformation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds the emote signal bit to the skin-layer byte sent to the server (see EmoteSync). */
@Mixin(Options.class)
public class OptionsMixin {
    @Inject(method = "buildPlayerInformation", at = @At("RETURN"), cancellable = true)
    private void basehunter$emoteBit(CallbackInfoReturnable<ClientInformation> cir) {
        if (!EmoteSync.bit()) return;
        ClientInformation c = cir.getReturnValue();
        cir.setReturnValue(new ClientInformation(c.language(), c.viewDistance(), c.chatVisibility(), c.chatColors(),
            c.modelCustomisation() | EmoteSync.BIT, c.mainHand(), c.textFilteringEnabled(), c.allowsListing(), c.particleStatus()));
    }
}
