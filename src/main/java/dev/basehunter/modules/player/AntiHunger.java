package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.PacketEvent;
import dev.basehunter.mixin.ServerboundMovePlayerPacketAccessor;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.BoolSetting;
import dev.basehunter.settings.Setting;
import dev.basehunter.settings.SettingGroup;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;

/** Use less food: hides sprinting and jumping from the server. */
public class AntiHunger extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Boolean> sprint = sg.add(new BoolSetting.Builder().name("sprint").description("Don't tell the server you're sprinting.").defaultValue(true).build());
    private final Setting<Boolean> ground = sg.add(new BoolSetting.Builder().name("ground-spoof").description("Say you're in the air while standing, so jumps don't cost food.").defaultValue(true).build());

    public AntiHunger() {
        super(Category.Player, "anti-hunger", "Lose hunger slower.");
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (sprint.get() && event.packet instanceof ServerboundPlayerCommandPacket p && p.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
            event.cancel();
        } else if (ground.get() && event.packet instanceof ServerboundMovePlayerPacket p && mc.player != null
            && mc.player.onGround() && mc.player.fallDistance <= 0 && mc.gameMode != null && !mc.gameMode.isDestroying()) {
            ((ServerboundMovePlayerPacketAccessor) p).basehunter$setOnGround(false);
        }
    }
}
