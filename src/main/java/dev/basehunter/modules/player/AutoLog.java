package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.Friends;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

public class AutoLog extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> health = sgGeneral.add(new IntSetting.Builder().name("health").description("Disconnect at or below this many hearts x2 (0 = off).").defaultValue(6).range(0, 19).build());
    private final Setting<Boolean> onPlayer = sgGeneral.add(new BoolSetting.Builder().name("on-player-nearby").description("Disconnect when a non-friend player gets close.").defaultValue(false).build());
    private final Setting<Integer> playerRange = sgGeneral.add(new IntSetting.Builder().name("player-range").defaultValue(64).min(8).sliderMax(256).visible(onPlayer::get).build());
    private final Setting<Integer> totems = sgGeneral.add(new IntSetting.Builder().name("totems-left").description("Disconnect when you have this many totems or fewer (0 = off).").defaultValue(0).range(0, 10).build());
    private final Setting<Boolean> ignoreFriends = sgGeneral.add(new BoolSetting.Builder().name("ignore-friends").defaultValue(true).visible(onPlayer::get).build());
    private final Setting<Boolean> toggleOff = sgGeneral.add(new BoolSetting.Builder().name("toggle-off").description("Turn itself off after logging, so you can log back in.").defaultValue(true).build());

    public AutoLog() {
        super(Category.Player, "auto-log", "Disconnects you when health is low or a player shows up.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        String reason = null;
        float hp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        if (health.get() > 0 && hp <= health.get()) reason = "health was " + (int) hp;
        if (reason == null && onPlayer.get()) {
            for (Player p : mc.level.players()) {
            if (dev.basehunter.util.FakeEntities.is(p)) continue;
                if (p == mc.player || (ignoreFriends.get() && Friends.isFriend(p))) continue;
                if (p.distanceTo(mc.player) <= playerRange.get()) { reason = p.getName().getString() + " came within " + (int) p.distanceTo(mc.player) + "m"; break; }
            }
        }
        if (reason == null && totems.get() > 0) {
            int n = dev.basehunter.util.InvUtils.find(net.minecraft.world.item.Items.TOTEM_OF_UNDYING).count();
            if (n <= totems.get()) reason = "only " + n + " totems left";
        }
        if (reason == null) return;
        if (toggleOff.get()) toggle();
        var conn = mc.getConnection();
        if (conn != null) conn.getConnection().disconnect(Component.literal("[Base Hunter] Auto Log: " + reason));
    }
}
