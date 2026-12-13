package dev.basehunter.modules.player;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;
import dev.basehunter.util.Dims;
import dev.basehunter.util.Waypoints;
import net.minecraft.client.gui.screens.DeathScreen;

public class AutoRespawn extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder().name("delay-ticks").description("Wait before respawning (20 = 1s).").defaultValue(0).range(0, 100).build());
    private final Setting<Boolean> logCoords = sgGeneral.add(new BoolSetting.Builder().name("chat-death-coords").defaultValue(true).build());
    private final Setting<Boolean> waypoint = sgGeneral.add(new BoolSetting.Builder().name("death-waypoint").description("Adds a waypoint where you died so you can get your stuff back.").defaultValue(true).build());

    private int timer = -1;

    public AutoRespawn() {
        super(Category.Player, "auto-respawn", "Respawns automatically and remembers where you died.");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!(mc.gui.screen() instanceof DeathScreen)) { timer = -1; return; }
        if (timer < 0) {
            timer = delay.get();
            int x = (int) mc.player.getX(), y = (int) mc.player.getY(), z = (int) mc.player.getZ();
            if (logCoords.get()) info("Died at (highlight)%d, %d, %d", x, y, z);
            if (waypoint.get()) Waypoints.add("Death " + x + "," + z, Dims.name(mc.level), x, y, z);
        }
        if (timer-- > 0) return;
        mc.player.respawn();
        mc.gui.setScreen(null);
        timer = -1;
    }
}
