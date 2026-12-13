package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;

public class AutoFish extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> reelDelay = sgGeneral.add(new IntSetting.Builder().name("reel-delay").description("Ticks after the splash before reeling in.").defaultValue(3).range(0, 20).build());
    private final Setting<Integer> castDelay = sgGeneral.add(new IntSetting.Builder().name("recast-delay").defaultValue(15).range(5, 60).build());

    private int reel = -1, cast = -1;

    public AutoFish() {
        super(Category.Player, "auto-fish", "Reels in when a fish bites and casts again (AFK fishing).");
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSoundPacket s) || mc.player == null || mc.player.fishing == null) return;
        if (s.getSound().value() != SoundEvents.FISHING_BOBBER_SPLASH) return;
        if (mc.player.fishing.distanceToSqr(s.getX(), s.getY(), s.getZ()) < 4 && reel < 0) reel = reelDelay.get();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!mc.player.getMainHandItem().is(Items.FISHING_ROD)) return;
        if (reel >= 0 && reel-- == 0) {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            cast = castDelay.get();
        }
        if (cast >= 0 && cast-- == 0 && mc.player.fishing == null) mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
    }
}
