package dev.basehunter.mixin;

import dev.basehunter.BaseHunter;
import dev.basehunter.event.ChunkDataEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"))
    private void basehunter$onChunk(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        LevelChunk chunk = mc.level.getChunk(packet.getX(), packet.getZ());
        BaseHunter.EVENT_BUS.post(new ChunkDataEvent(chunk));
    }
}
