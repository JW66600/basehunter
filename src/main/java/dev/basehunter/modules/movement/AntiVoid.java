package dev.basehunter.modules.movement;

import dev.basehunter.event.EventHandler;
import dev.basehunter.event.TickEvent;
import dev.basehunter.module.Category;
import dev.basehunter.module.Module;
import dev.basehunter.settings.*;

/** Stops you falling into the void: bounces you back up when you drop below the world. */
public class AntiVoid extends Module {
    public enum Mode { Bounce, Hover }
    private final SettingGroup sg = settings.getDefaultGroup();
    private final Setting<Mode> mode = sg.add(new EnumSetting.Builder<Mode>().name("mode").defaultValue(Mode.Bounce).build());
    private final Setting<Integer> depth = sg.add(new IntSetting.Builder().name("trigger-depth")
        .description("Blocks below the bottom of the world before it kicks in.").defaultValue(2).range(0, 30).build());

    public AntiVoid() {
        super(Category.Movement, "anti-void", "Saves you from falling into the void (end islands, void worlds).");
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        var p = mc.player;
        if (p == null || p.getY() > mc.level.getMinY() - depth.get()) return;
        var v = p.getDeltaMovement();
        if (mode.get() == Mode.Bounce) p.setDeltaMovement(v.x, 1.2, v.z);
        else p.setDeltaMovement(v.x, Math.max(0, v.y), v.z);
        p.resetFallDistance();
    }
}
